package server

import (
	"context"
	"crypto/sha256"
	"net"
	"slices"
	"sync"
	"sync/atomic"
	"time"
)

const (
	wgRelayWorkerQueue = 64
	wgRelayIdleTimeout = 90 * time.Second
)

type wireGuardRelayKey struct {
	deviceID   string
	publicKey  string
	credential [sha256.Size]byte
}

func wireGuardRelayIdentity(conn net.Conn, deviceID, password string) (wireGuardRelayKey, bool) {
	if deviceID == "" || deviceID == "unknown" || password == "" {
		return wireGuardRelayKey{}, false
	}
	// Legacy connections may lack a WRAP binding. They can still use their
	// individual UDP socket, but must never enter a shared relay.
	if !checkConnectionCredential(conn, password, true) {
		return wireGuardRelayKey{}, false
	}
	dbMutex.Lock()
	defer dbMutex.Unlock()
	dev := db.Devices[deviceID]
	if dev == nil || dev.PubKey == "" || dev.IP == "" {
		return wireGuardRelayKey{}, false
	}
	if password != db.MainPassword {
		entry := db.Passwords[password]
		if entry == nil || entry.IsDeactivated || isPasswordExpired(entry) {
			return wireGuardRelayKey{}, false
		}
		bound := slices.Contains(entry.DeviceIDs, deviceID) ||
			(len(entry.DeviceIDs) == 0 && entry.DeviceID == deviceID)
		if !bound {
			return wireGuardRelayKey{}, false
		}
	}
	return wireGuardRelayKey{deviceID, dev.PubKey, sha256.Sum256([]byte(password))}, true
}

// Each device has one UDP endpoint from WireGuard's perspective. Its encrypted
// responses can therefore be distributed to any of its authenticated sessions.
type wireGuardRelayPool struct {
	endpoint string
	mu       sync.Mutex
	sessions map[wireGuardRelayKey]*wireGuardRelaySession
}

type wireGuardRelaySession struct {
	conn   net.Conn
	mu     sync.Mutex
	group  downlinkGroup
	failed bool
}

func (p *wireGuardRelayPool) attach(key wireGuardRelayKey, conn net.Conn) (*wireGuardRelaySession, *downlinkWorker, error) {
	p.mu.Lock()
	defer p.mu.Unlock()
	s := p.sessions[key]
	if s == nil {
		udp, err := net.Dial("udp", p.endpoint)
		if err != nil {
			return nil, nil, err
		}
		setWireGuardRelayBuffers(udp)
		s = &wireGuardRelaySession{conn: udp}
		if p.sessions == nil {
			p.sessions = make(map[wireGuardRelayKey]*wireGuardRelaySession)
		}
		p.sessions[key] = s
		go s.readDownlink()
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.failed {
		return nil, nil, net.ErrClosed
	}
	w := newDownlinkWorker(conn, wgRelayWorkerQueue, func(n int, err error) {
		if err == nil {
			atomic.AddInt64(&totalBytesToClient, int64(n))
		}
	})
	s.group.workers = append(s.group.workers, w)
	return s, w, nil
}

func (p *wireGuardRelayPool) detach(key wireGuardRelayKey, s *wireGuardRelaySession, w *downlinkWorker) {
	p.mu.Lock()
	s.mu.Lock()
	s.group.remove(w)
	empty := len(s.group.workers) == 0
	s.mu.Unlock()
	if empty {
		delete(p.sessions, key)
		_ = s.conn.Close()
	}
	p.mu.Unlock()
	w.stop()
}

func (s *wireGuardRelaySession) readDownlink() {
	buf := getBuf()
	defer putBuf(buf)
	for {
		n, err := s.conn.Read(*buf)
		if err != nil {
			s.mu.Lock()
			s.failed = true
			workers := append([]*downlinkWorker(nil), s.group.workers...)
			s.mu.Unlock()
			for _, worker := range workers {
				_ = worker.conn.Close()
			}
			return
		}
		s.mu.Lock()
		s.group.enqueue((*buf)[:n])
		s.mu.Unlock()
	}
}

func (p *wireGuardRelayPool) proxy(ctx context.Context, key wireGuardRelayKey, client net.Conn, firstPacket []byte) bool {
	s, w, err := p.attach(key, client)
	if err != nil {
		return false
	}
	defer p.detach(key, s, w)
	stop := context.AfterFunc(ctx, func() { _ = client.Close() })
	defer stop()

	buf := getBuf()
	defer putBuf(buf)
	for pkt := firstPacket; ; {
		if !isRawKeepalive(pkt) {
			n, err := s.conn.Write(pkt)
			if err != nil {
				return true
			}
			atomic.AddInt64(&totalBytesFromClient, int64(n))
		}
		if err := client.SetReadDeadline(time.Now().Add(wgRelayIdleTimeout)); err != nil {
			return true
		}
		n, err := client.Read(*buf)
		if err != nil {
			return true
		}
		pkt = (*buf)[:n]
	}
}

func setWireGuardRelayBuffers(conn net.Conn) {
	if udp, ok := conn.(*net.UDPConn); ok {
		_ = udp.SetReadBuffer(2 * 1024 * 1024)
		_ = udp.SetWriteBuffer(2 * 1024 * 1024)
	}
}
