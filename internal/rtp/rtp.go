package rtp

import (
	"crypto/cipher"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/binary"
	"errors"
	"fmt"
	"strings"
	"sync"
	"time"

	"golang.org/x/crypto/chacha20poly1305"
)

const (
	replayWindowPackets    = uint64(4096)
	replayWindowMaxEntries = 8192
	OfferPackets           = 10
	extTimestampLimit      = uint32(1 << 31)
	PadPayloadLimit        = 1000
	AudioPT                = 111
	VideoPT                = 96
	AudioMaxWire           = 300
	AudioMinWire           = 100
	AudioPadSpread         = 50
	obfsVideoMarkerOdds    = 8
	OpusFrameTicks         = 960
	obfsMaxFrameRun        = 1 << 16
)

var errObfsRekey = errors.New("obfs: RTP timestamp exhausted, reconnect required")

type replayStream struct {
	ssrc    uint32
	highest uint64
	seen    map[[12]byte]uint64
}

type ReplayWindow struct {
	mu      sync.Mutex
	streams []*replayStream
}

func (w *ReplayWindow) Accept(key, wire []byte) bool {
	if len(wire) < HeaderLenLegacy {
		return false
	}
	ssrc := binary.BigEndian.Uint32(wire[8:12])
	seq := binary.BigEndian.Uint16(wire[2:4])
	ts := binary.BigEndian.Uint32(wire[4:8])
	var nonce [12]byte
	copy(nonce[:], Nonce(ssrc, seq, ts))
	w.mu.Lock()
	defer w.mu.Unlock()
	s := w.stream(key, ssrc, seq)
	if s == nil {
		return false
	}
	return s.accept(nonce, seq)
}

func (w *ReplayWindow) Paired() bool {
	w.mu.Lock()
	defer w.mu.Unlock()
	return len(w.streams) == 2
}

func (w *ReplayWindow) stream(key []byte, ssrc uint32, seq uint16) *replayStream {
	for _, s := range w.streams {
		if s.ssrc == ssrc {
			return s
		}
	}
	switch len(w.streams) {
	case 0:
	case 1:
		first := w.streams[0].ssrc
		if ssrc != PartnerSSRC(key, first) && PartnerSSRC(key, ssrc) != first {
			return nil
		}
	default:
		return nil
	}
	s := &replayStream{
		ssrc:    ssrc,
		highest: 1<<32 | uint64(seq),
		seen:    make(map[[12]byte]uint64, 4096),
	}
	w.streams = append(w.streams, s)
	return s
}

func (s *replayStream) accept(nonce [12]byte, seq uint16) bool {
	if _, exists := s.seen[nonce]; exists {
		return false
	}
	index := s.highest&^0xffff | uint64(seq)
	if index+(1<<15) < s.highest {
		index += 1 << 16
	} else if index > s.highest+(1<<15) {
		index -= 1 << 16
	}
	if index+replayWindowPackets < s.highest {
		return false
	}
	if index > s.highest {
		s.highest = index
	}
	if len(s.seen) >= replayWindowMaxEntries {
		cutoff := s.highest - replayWindowPackets
		for value, packetIndex := range s.seen {
			if packetIndex < cutoff {
				delete(s.seen, value)
			}
		}
		if len(s.seen) >= replayWindowMaxEntries {
			return false
		}
	}
	s.seen[nonce] = index
	return true
}

func PartnerSSRC(key []byte, ssrc uint32) uint32 {
	mac := hmac.New(sha256.New, key)
	var b [4]byte
	binary.BigEndian.PutUint32(b[:], ssrc)
	mac.Write([]byte("rtp-video-ssrc"))
	mac.Write(b[:])
	partner := binary.BigEndian.Uint32(mac.Sum(nil))
	if partner == ssrc {
		partner ^= 1
	}
	return partner
}

type rtpVideoStream struct {
	ssrc    uint32
	initSeq uint16
	base    uint32
	count   uint64
	start   time.Time
	last    int64
}

type State struct {
	mu       sync.Mutex
	initSeq  uint16
	initTs   uint32
	count    uint64
	offer    int
	ext      bool
	extBase  uint32
	extStart time.Time
	extLast  int64
	frameRun int
	lastTs   uint32
	twcc     uint16
	announce bool
	marks    int
	dual     bool
	video    rtpVideoStream
}

func NewState() (*State, error) {
	var buf [14]byte
	if _, err := rand.Read(buf[:]); err != nil {
		return nil, err
	}
	initTs := binary.BigEndian.Uint32(buf[2:6])
	return &State{
		initSeq: binary.BigEndian.Uint16(buf[0:2]),
		initTs:  initTs,
		lastTs:  initTs,
		twcc:    binary.BigEndian.Uint16(buf[6:8]),
		video: rtpVideoStream{
			initSeq: binary.BigEndian.Uint16(buf[8:10]),
			base:    binary.BigEndian.Uint32(buf[10:14]),
		},
	}, nil
}

func (s *State) OfferExtension() {
	s.mu.Lock()
	defer s.mu.Unlock()
	if !s.ext {
		s.offer = OfferPackets
	}
}

func (s *State) AnnounceDual() {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.announce = true
}

func (s *State) EnableExtension() {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.ext {
		return
	}
	s.ext = true
	s.offer = 0
	s.extBase = s.lastTs + 1
	s.extStart = time.Now()
	s.extLast = -1
	if s.announce {
		s.marks = OfferPackets
	}
}

func (s *State) ExtensionEnabled() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.ext
}

func (s *State) EnableDual(key []byte, ssrc uint32) bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.dual || !s.ext {
		return false
	}
	s.dual = true
	s.marks = OfferPackets
	s.video.ssrc = PartnerSSRC(key, ssrc)
	s.video.start = time.Now()
	s.video.last = -1
	return true
}

func (s *State) DualEnabled() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.dual
}

type rtpFields struct {
	ssrc   uint32
	pt     uint8
	seq    uint16
	ts     uint32
	marker bool
	ext    bool
	dual   bool
	video  bool
	abs    uint32
	twcc   uint16
}

func (s *State) next(cfg *Config, payloadLen int) (rtpFields, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.dual && HeaderLenFull+payloadLen+chacha20poly1305.Overhead > AudioMaxWire {
		return s.nextVideo()
	}
	pt := cfg.PayloadType
	if s.dual {
		pt = AudioPT
	}
	c := s.count
	s.count++
	f := rtpFields{ssrc: cfg.SSRC, pt: pt, seq: s.initSeq + uint16(c), dual: s.dual}
	if !s.ext {
		f.ts = s.initTs + uint32(c)*960 + uint32(c>>16)
		s.lastTs = f.ts
		if s.offer > 0 {
			s.offer--
			f.marker = true
		}
		return f, nil
	}
	progress := int64(rtpTicks(time.Since(s.extStart), pt))
	if pt == AudioPT {
		progress -= progress % OpusFrameTicks
		if progress < s.extLast {
			progress = s.extLast
		}
		if progress == s.extLast && s.frameRun >= obfsMaxFrameRun {
			progress += OpusFrameTicks
		}
	} else if progress <= s.extLast {
		progress = s.extLast + 1
	}
	if progress >= int64(extTimestampLimit) {
		return f, errObfsRekey
	}
	if progress == s.extLast {
		s.frameRun++
	} else {
		s.frameRun = 1
	}
	s.extLast = progress
	f.ts = s.extBase + uint32(progress)
	s.lastTs = f.ts
	if s.marks > 0 {
		s.marks--
		f.marker = true
	}
	s.stamp(&f)
	return f, nil
}

func (s *State) nextVideo() (rtpFields, error) {
	v := &s.video
	c := v.count
	v.count++
	f := rtpFields{ssrc: v.ssrc, pt: VideoPT, seq: v.initSeq + uint16(c), dual: true, video: true}
	progress := int64(rtpTicks(time.Since(v.start), VideoPT))
	if progress <= v.last {
		progress = v.last + 1
	}
	if progress >= int64(extTimestampLimit) {
		return f, errObfsRekey
	}
	v.last = progress
	f.ts = v.base + uint32(progress)
	s.stamp(&f)
	return f, nil
}

func (s *State) stamp(f *rtpFields) {
	f.ext = true
	f.abs = AbsSendTime(time.Now())
	f.twcc = s.twcc
	s.twcc++
}

func rtpTicks(elapsed time.Duration, payloadType uint8) uint64 {
	rate := uint64(48000)
	if payloadType == VideoPT {
		rate = 90000
	}
	secs := uint64(elapsed / time.Second)
	nanos := uint64(elapsed % time.Second)
	return secs*rate + nanos*rate/uint64(time.Second)
}

func AbsSendTime(t time.Time) uint32 {
	frac := uint64(t.Nanosecond()) << 18 / uint64(time.Second)
	return uint32(uint64(t.Unix())<<18|frac) & 0xffffff
}

func obfsShape(cfg *Config, f *rtpFields, payloadLen int) (int, error) {
	if !f.dual && (cfg.PaddingMax <= 0 || payloadLen >= PadPayloadLimit) {
		return 0, nil
	}
	var rnd [2]byte
	if _, err := rand.Read(rnd[:]); err != nil {
		return 0, err
	}
	if !f.dual {
		return int(rnd[0]) % (cfg.PaddingMax + 1), nil
	}
	if f.video {
		f.marker = rnd[0]%obfsVideoMarkerOdds == 0
		return 0, nil
	}
	wire := HeaderLenFull + payloadLen + chacha20poly1305.Overhead
	if wire >= AudioMinWire {
		return 0, nil
	}
	return AudioMinWire + int(rnd[1])%(AudioPadSpread+1) - wire, nil
}

func Nonce(ssrc uint32, seq uint16, ts uint32) []byte {
	n := make([]byte, 12)
	binary.BigEndian.PutUint32(n[0:4], ssrc)
	binary.BigEndian.PutUint16(n[4:6], seq)
	binary.BigEndian.PutUint32(n[8:12], ts)
	return n
}

const (
	HeaderLenFull   = 24
	HeaderLenLegacy = 12
)

func putRTPHeader(out []byte, f rtpFields, padded bool) int {
	out[0] = 0x80
	if padded {
		out[0] |= 0x20
	}
	out[1] = f.pt & 0x7F
	if f.marker {
		out[1] |= 0x80
	}
	binary.BigEndian.PutUint16(out[2:4], f.seq)
	binary.BigEndian.PutUint32(out[4:8], f.ts)
	binary.BigEndian.PutUint32(out[8:12], f.ssrc)
	if !f.ext {
		return HeaderLenLegacy
	}
	out[0] |= 0x10
	out[12], out[13], out[14], out[15] = 0xbe, 0xde, 0x00, 0x02
	out[16] = 0x32
	out[17], out[18], out[19] = byte(f.abs>>16), byte(f.abs>>8), byte(f.abs)
	out[20] = 0x51
	binary.BigEndian.PutUint16(out[21:23], f.twcc)
	out[23] = 0
	return HeaderLenFull
}

func rtpHeaderLength(wire []byte) (int, error) {
	if wire[0]&0x10 == 0 {
		return HeaderLenLegacy, nil
	}
	if len(wire) < HeaderLenLegacy+4 {
		return 0, errors.New("obfs: packet too short for declared extension")
	}
	return HeaderLenLegacy + 4 + 4*int(binary.BigEndian.Uint16(wire[14:16])), nil
}

func HasExtension(wire []byte) bool {
	return len(wire) > 0 && wire[0]&0x10 != 0
}

func PeerAcceptsDual(wire []byte) bool {
	return len(wire) > 1 && wire[0]&0x10 != 0 && wire[1]&0x80 != 0
}

func PeerWantsExtension(wire []byte) bool {
	return len(wire) > 1 && (wire[0]&0x10 != 0 || wire[1]&0x80 != 0)
}

type Config struct {
	SSRC        uint32
	PayloadType uint8
	PaddingMax  int
	Unified     bool
}

func NewConfig(mode string) (*Config, error) {
	var buf [4]byte
	if _, err := rand.Read(buf[:]); err != nil {
		return nil, err
	}
	pt := uint8(111)
	pad := 24
	mode = NormalizeMode(mode)
	if mode == "video" {
		pt = 96
		pad = 60
	}
	return &Config{
		SSRC:        binary.BigEndian.Uint32(buf[:]),
		PayloadType: pt,
		PaddingMax:  pad,
		Unified:     mode == "unified",
	}, nil
}

// Wrap упаковывает payload в RTP-obfs кадр. dst переиспользуется
// как выходной буфер, если его вместимости хватает (передайте nil, чтобы
// всегда аллоцировать новый — используется клиентской стороной go_client,
// отдельным модулем, где эта функция не переиспользуется построчно).
func Wrap(aead cipher.AEAD, payload []byte, cfg *Config, state *State, dst []byte) ([]byte, error) {
	if len(payload) == 0 {
		return nil, errors.New("obfs: empty payload")
	}
	f, err := state.next(cfg, len(payload))
	if err != nil {
		return nil, err
	}
	nonce := Nonce(f.ssrc, f.seq, f.ts)

	padTotal, err := obfsShape(cfg, &f, len(payload))
	if err != nil {
		return nil, fmt.Errorf("obfs: padding random: %w", err)
	}
	headerLen := HeaderLenLegacy
	if f.ext {
		headerLen = HeaderLenFull
	}
	outLen := headerLen + len(payload) + chacha20poly1305.Overhead + padTotal
	out := dst
	if cap(out) < outLen {
		out = make([]byte, outLen)
	} else {
		out = out[:outLen]
	}

	putRTPHeader(out, f, padTotal > 0)

	sealed := aead.Seal(out[headerLen:headerLen], nonce, payload, out[:headerLen])
	padStart := headerLen + len(sealed)
	if padTotal > 1 {
		if _, err := rand.Read(out[padStart : padStart+padTotal-1]); err != nil {
			return nil, fmt.Errorf("obfs: padding bytes: %w", err)
		}
	}
	if padTotal > 0 {
		out[outLen-1] = byte(padTotal)
	}
	return out, nil
}

func Unwrap(aead cipher.AEAD, wire, dst []byte) (int, error) {
	if len(wire) < HeaderLenLegacy+1 {
		return 0, errors.New("obfs: packet too short")
	}
	if (wire[0] >> 6) != 2 {
		return 0, errors.New("obfs: not RTP v2")
	}
	headerLen, err := rtpHeaderLength(wire)
	if err != nil {
		return 0, err
	}
	if len(wire) < headerLen+1 {
		return 0, errors.New("obfs: packet too short for declared extension")
	}
	seq := binary.BigEndian.Uint16(wire[2:4])
	ts := binary.BigEndian.Uint32(wire[4:8])
	ssrc := binary.BigEndian.Uint32(wire[8:12])

	payloadEnd := len(wire)
	if wire[0]&0x20 != 0 {
		padLen := int(wire[len(wire)-1])
		if padLen == 0 || padLen > payloadEnd-headerLen {
			return 0, fmt.Errorf("obfs: invalid padding length %d", padLen)
		}
		payloadEnd -= padLen
	}
	ciphertextLen := payloadEnd - headerLen
	if ciphertextLen <= chacha20poly1305.Overhead {
		return 0, errors.New("obfs: no payload")
	}
	if ciphertextLen-chacha20poly1305.Overhead > len(dst) {
		return 0, errors.New("obfs: dst buffer too small")
	}
	nonce := Nonce(ssrc, seq, ts)
	plain, err := aead.Open(dst[:0], nonce, wire[headerLen:payloadEnd], wire[:headerLen])
	if err != nil {
		return 0, fmt.Errorf("obfs: auth: %w", err)
	}
	return len(plain), nil
}
func IsPacket(wire []byte) bool {
	if len(wire) < HeaderLenLegacy+1 {
		return false
	}
	if (wire[0] >> 6) != 2 {
		return false
	}
	pt := wire[1] & 0x7F
	return pt == 111 || pt == 96
}

// socketBufSize — размер SO_RCVBUF/SO_SNDBUF на общем UDP-сокете листенера.
// Без явной установки сокет сидит на дефолте ядра (обычно ~212KB), хотя
// net.core.rmem_max/wmem_max уже подняты sysctl'ом (см. enableBBR). При
// сотнях одновременных клиентов на одном сокете дефолтный буфер — источник
// молчаливых ENOBUFS-дропов под всплеском нагрузки.
const socketBufSize = 8 * 1024 * 1024

func NormalizeMode(mode string) string {
	switch strings.ToLower(strings.TrimSpace(mode)) {
	case "video":
		return "video"
	case "unified":
		return "unified"
	default:
		return "audio"
	}
}
