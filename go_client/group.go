package main

import (
	"context"
	"errors"
	"log"
	"math/rand"
	"net"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

const workersPerGroup = 9
const allocateGateInterval = 100 * time.Millisecond

var errNoGuestCallLink = errors.New("ни одно приглашение не дало доступ к TURN для гостя")

func callLinkUnavailableForGuest(err error) bool {
	if _, ok := asCallUnavailableError(err); ok {
		return true
	}
	return err != nil && strings.Contains(strings.ToLower(err.Error()), "call requires auth")
}

func fetchGroupTurnCredentials(
	ctx context.Context,
	groupID int,
	hashes []string,
	hashIndex int,
	tryGuestAlternatives bool,
	fetch func(context.Context, string, int) (string, string, []string, error),
) (string, *Credentials, error) {
	attempts := 1
	if tryGuestAlternatives {
		attempts = len(hashes)
	}
	streamID := groupID * 100
	for offset := 0; offset < attempts; offset++ {
		if err := ctx.Err(); err != nil {
			return "", nil, err
		}
		index := (hashIndex + offset) % len(hashes)
		hash := hashes[index]
		log.Printf("[ГРУППА #%d] Запрашиваем параметры TURN для приглашения №%d", groupID, index+1)
		user, pass, urls, err := fetch(ctx, hash, streamID)
		if err == nil {
			return hash, &Credentials{User: user, Pass: pass, TurnURLs: urls, CacheStreamID: streamID}, nil
		}
		if !tryGuestAlternatives || !callLinkUnavailableForGuest(err) {
			return "", nil, err
		}
		log.Printf("[ГРУППА #%d] Гостевой доступ по приглашению №%d недоступен", groupID, index+1)
	}
	return "", nil, errNoGuestCallLink
}

// WorkerGroup:
// Воркеры одной группы используют общие параметры TURN.
func WorkerGroup(
	ctx context.Context,
	groupID int,
	hashIndex int,
	tp *TurnParams,
	peer *net.UDPAddr,
	d *Dispatcher,
	localPort string,
	getConfig bool,
	configCh chan<- string,
	workerIDs []int,
	pauseFlag *int32,
	deviceID, password string,
	stats *Stats,
	waitReady <-chan bool,
	signalReady chan<- bool,
	cancelGroups context.CancelFunc,
) {
	teams := getVkAuthMode() == vkAuthModeTeams
	var signalOnce sync.Once
	signalNext := func(ready bool) {
		if signalReady == nil {
			return
		}
		signalOnce.Do(func() {
			signalReady <- ready
			close(signalReady)
		})
	}
	if teams {
		defer signalNext(false)
	}

	if waitReady != nil {
		log.Printf("[ГРУППА #%d] Ожидание сигнала от предыдущей группы...", groupID)
		select {
		case ready := <-waitReady:
			if !ready {
				return
			}
		case <-ctx.Done():
			return
		}
	}

	// Doze-mode пауза
	for atomic.LoadInt32(pauseFlag) != 0 {
		if ctx.Err() != nil {
			return
		}
		time.Sleep(1 * time.Second)
	}

	var hash string
	var creds *Credentials
	var err error
	fetchCreds := GetCreds
	if tp.VKWorkerAccounts {
		fetchCreds = func(ctx context.Context, link string, _ int) (string, string, []string, error) {
			return requestWorkerTurnCreds(ctx, link, groupID)
		}
	}
	tryGuestAlternatives := getConfig && getVkAuthMode() == "anonymous"
	hash, creds, err = fetchGroupTurnCredentials(ctx, groupID, tp.Hashes, hashIndex, tryGuestAlternatives, fetchCreds)
	for delay := 5 * time.Second; err != nil; delay = min(2*delay, time.Minute) {
		if ctx.Err() != nil {
			return
		}
		log.Printf("[ГРУППА #%d] Ошибка кредов: %v", groupID, err)
		if getConfig && errors.Is(err, errNoGuestCallLink) {
			log.Print("VK_GUEST_LINKS_UNAVAILABLE")
			cancelGroups()
			return
		}
		if !teams {
			signalNext(true)
		}
		if tp.VKWorkerAccounts {
			return // An interactive login failure requires user action.
		}
		if errors.Is(err, errTeamsQueueDenied) {
			if getConfig {
				log.Printf("FATAL_AUTH: %v", err)
			}
			return
		}
		if wait := teamsRetryAfter(err); wait > 0 {
			if !waitForTeamsCall(ctx, max(wait, delay)) {
				return
			}
		} else {
			select {
			case <-ctx.Done():
				return
			case <-time.After(delay):
			}
		}
		hash, creds, err = fetchGroupTurnCredentials(ctx, groupID, tp.Hashes, hashIndex, tryGuestAlternatives, fetchCreds)
	}
	if tp.VKWorkerAccounts {
		getConfig = tp.workerConfigClaimed.CompareAndSwap(false, true)
	}
	var configSent int32
	if !getConfig {
		configSent = 1
	}
	var credStreamID int
	if creds != nil {
		credStreamID = creds.CacheStreamID
		log.Printf("[ГРУППА #%d] Креды OK, TURN: %v, %d воркеров", groupID, creds.TurnURLs, len(workerIDs))
	}

	var configRequestInFlight int32
	var wg sync.WaitGroup
	var credsMu sync.RWMutex
	var refreshMu sync.Mutex
	var lastCredRefresh atomic.Int64

	refreshCreds := func(reason string) bool {
		refreshMu.Lock()
		defer refreshMu.Unlock()

		now := time.Now().Unix()
		last := lastCredRefresh.Load()
		if last > 0 && now-last < 15 {
			log.Printf("[TURN] Креды уже обновлялись %d сек назад, ждём следующий retry (%s)", now-last, reason)
			return true
		}

		getStreamCache(credStreamID).invalidate(credStreamID)
		if getVkAuthMode() == "account" && !tp.VKWorkerAccounts {
			invalidateInjectedTurnCreds(hash)
		}
		u, p, urls, refreshErr := fetchCreds(ctx, hash, credStreamID)
		if refreshErr != nil {
			log.Printf("[TURN] Не удалось обновить креды после %s: %v", reason, refreshErr)
			return false
		}

		credsMu.Lock()
		creds = &Credentials{User: u, Pass: p, TurnURLs: urls, CacheStreamID: credStreamID}
		credsMu.Unlock()
		lastCredRefresh.Store(time.Now().Unix())
		log.Printf("[TURN] Креды обновлены после %s, TURN urls=%d", reason, len(urls))
		return true
	}

	var onWorkerReady func()
	if teams {
		onWorkerReady = func() { signalNext(true) }
	} else if signalReady != nil {
		time.AfterFunc(time.Duration(500+rand.Intn(250))*time.Millisecond, func() { signalNext(true) })
	}

	allocateTicker := time.NewTicker(allocateGateInterval)
	defer allocateTicker.Stop()

	for i, wid := range workerIDs {
		wg.Add(1)

		// Stagger: 75мс между воркерами
		workerDelay := time.Duration(i) * 75 * time.Millisecond

		go func(wid int, delay time.Duration) {
			defer wg.Done()

			if delay > 0 {
				select {
				case <-time.After(delay):
				case <-ctx.Done():
					return
				}
			}

			shouldGetConfig := getConfig
			attempt := 0

			for {
				if ctx.Err() != nil {
					return
				}

				var getConf bool
				if shouldGetConfig && atomic.LoadInt32(&configSent) == 0 {
					getConf = atomic.CompareAndSwapInt32(&configRequestInFlight, 0, 1)
				}
				credsMu.RLock()
				credsSnapshot := *creds
				credsSnapshot.TurnURLs = cloneStringSlice(creds.TurnURLs)
				credsMu.RUnlock()
				var cc chan<- string
				if getConf {
					cc = configCh
				}

				configDelivered, sessErr := RunSession(ctx, tp, peer, d, localPort,
					getConf, cc, wid, &credsSnapshot, deviceID, password, stats, allocateTicker.C, onWorkerReady)

				quotaRetry := false
				fastRetry := false
				if getConf {
					if configDelivered {
						atomic.StoreInt32(&configSent, 1)
					} else {
						atomic.StoreInt32(&configRequestInFlight, 0)
					}
				}

				if sessErr != nil {
					if ctx.Err() != nil {
						return
					}
					errStr := sessErr.Error()
					errStrLower := strings.ToLower(errStr)

					turnAllocAttrMissing := strings.Contains(errStrLower, "turn allocate") &&
						strings.Contains(errStrLower, "attribute not found")
					isTurnQuota := strings.Contains(errStrLower, "quota") || strings.Contains(errStr, "486")
					quotaRetry = isTurnQuota
					fastRetry = strings.Contains(errStrLower, "broken pipe") ||
						strings.Contains(errStrLower, "connection reset by peer") ||
						strings.Contains(errStrLower, "unexpected eof")

					turnCredRefreshNeeded := !isTurnQuota && (turnAllocAttrMissing ||
						strings.Contains(errStrLower, "turn allocate auth") ||
						strings.Contains(errStrLower, "invalid credential") ||
						strings.Contains(errStrLower, "stale nonce") ||
						strings.Contains(errStrLower, "allocation mismatch") ||
						strings.Contains(errStrLower, "error 508"))

					if hint := workerErrorHint(sessErr); hint != "" {
						errStr += " | " + hint
					} else if strings.Contains(errStrLower, "rate limit") ||
						strings.Contains(errStrLower, "flood control") ||
						strings.Contains(errStrLower, "ip mismatch") ||
						strings.Contains(errStrLower, "error 29") {
						errStr += " (ошибка со стороны ВК)"
					}

					if strings.Contains(errStr, "хеш мёртв") ||
						strings.Contains(errStr, "FATAL_AUTH") {
						log.Printf("[ВОРКЕР #%d] Фатальная ошибка: %s", wid, errStr)
						return
					}

					attempt++
					if isTurnQuota {
						log.Printf("[ВОРКЕР #%d] [TURN] Квота relay исчерпана, ждём: %s", wid, errStr)
					} else if turnAllocAttrMissing {
						log.Printf("[ВОРКЕР #%d] [TURN] Allocate вернул неполный ответ, обновляем TURN-креды и повторяем (попытка %d): %s", wid, attempt, errStr)
						refreshCreds("TURN Allocate attribute-not-found")
					} else if turnCredRefreshNeeded {
						log.Printf("[ВОРКЕР #%d] [TURN] Ошибка allocation/кредов, обновляем TURN-креды и повторяем (попытка %d): %s", wid, attempt, errStr)
						refreshCreds("TURN allocation error")
					} else {
						log.Printf("[ВОРКЕР #%d] Ошибка (попытка %d): %s", wid, attempt, errStr)
					}

					// Если ошибка STUN (credentials invalid), воркер не сможет переподключиться. Завершаем.
					isStunDeath := strings.Contains(errStrLower, "error 29") ||
						strings.Contains(errStrLower, "cannot create socket")

					if isStunDeath {
						log.Printf("[ВОРКЕР #%d] Невосстановимая TURN/STUN ошибка, завершение: %s", wid, errStr)
						return
					}
				}

				if ctx.Err() != nil {
					return
				}

				retryDelay := time.Duration(5+rand.Intn(11)) * time.Second
				if quotaRetry {
					retryDelay = time.Duration(30+rand.Intn(31)) * time.Second
				} else if fastRetry {
					retryDelay = time.Duration(1+rand.Intn(3)) * time.Second
				}
				select {
				case <-time.After(retryDelay):
				case <-ctx.Done():
					return
				}
			}
		}(wid, workerDelay)
	}

	wg.Wait()
	log.Printf("[ГРУППА #%d] Все воркеры группы завершились.", groupID)
}

// ParseHashes — парсит строку хешей
func ParseHashes(raw string) []string {
	var result []string
	seen := make(map[string]struct{})
	for _, h := range strings.FieldsFunc(raw, func(r rune) bool {
		return r == ',' || r == ';' || r == '\n' || r == '\r' || r == '\t' || r == ' '
	}) {
		h = normalizeVKJoinHash(h)
		if h != "" {
			if _, exists := seen[h]; exists {
				continue
			}
			seen[h] = struct{}{}
			result = append(result, h)
		}
	}
	return result
}

func normalizeVKJoinHash(input string) string {
	s := strings.Trim(strings.TrimSpace(input), "<>\"'")
	if s == "" {
		return ""
	}

	lower := strings.ToLower(s)
	if idx := strings.Index(lower, "/call/join/"); idx >= 0 {
		s = s[idx+len("/call/join/"):]
	} else if strings.HasPrefix(lower, "http://") || strings.HasPrefix(lower, "https://") {
		return ""
	}

	if idx := strings.IndexAny(s, "?#/"); idx != -1 {
		s = s[:idx]
	}
	return strings.Trim(strings.TrimSpace(s), "/")
}

// TurnParams — конфигурация TURN
type TurnParams struct {
	configReady         chan struct{}
	configOnce          sync.Once
	workerConfigClaimed atomic.Bool
	VKWorkerAccounts    bool
	Host                string
	Port                string
	Hashes              []string
	WrapKey             []byte // Password-derived WRAP key (32 bytes), nil = disabled
	ObfsMode            string // "audio" or "video" — RTP masking mode
	NoTLS               bool   // Direct UDP mode without DTLS/TURN relay
	RawMode             bool   // Raw-IP mode without WireGuard
	TCPTransport        bool   // TURN over TCP instead of UDP
}

// Credentials — учетные данные TURN
type Credentials struct {
	User          string
	Pass          string
	TurnURLs      []string
	CacheStreamID int
}
