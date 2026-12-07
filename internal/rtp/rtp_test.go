package rtp

import (
	"bytes"
	"encoding/binary"
	"errors"
	"golang.org/x/crypto/chacha20poly1305"
	"testing"
	"time"
)

func TestObfsExtensionStopsBeforeTimestampWrap(t *testing.T) {
	key := bytes.Repeat([]byte{42}, 32)
	cfg, _ := NewConfig("audio")
	st, _ := NewState()
	aead, _ := chacha20poly1305.New(key)
	st.EnableExtension()
	st.mu.Lock()
	st.extStart = time.Now().Add(-time.Duration(extTimestampLimit/48000+1) * time.Second)
	st.mu.Unlock()
	if _, err := Wrap(aead, []byte("x"), cfg, st, nil); !errors.Is(err, errObfsRekey) {
		t.Fatalf("err = %v, want errObfsRekey", err)
	}
}

func TestObfsAudioFrameRunIsCapped(t *testing.T) {
	key := bytes.Repeat([]byte{42}, 32)
	cfg, _ := NewConfig("audio")
	st, _ := NewState()
	aead, _ := chacha20poly1305.New(key)
	st.EnableExtension()
	st.mu.Lock()
	st.extLast = 1000 * OpusFrameTicks
	st.frameRun = obfsMaxFrameRun - 2
	st.mu.Unlock()
	ts := func() uint32 {
		return binary.BigEndian.Uint32(mustWrap(t, aead, []byte("x"), cfg, st)[4:8])
	}
	first := ts()
	if second := ts(); second != first {
		t.Fatalf("frame changed before the run was full: %d -> %d", first, second)
	}
	if third := ts(); third-first != OpusFrameTicks {
		t.Fatalf("frame after a full run moved by %d", third-first)
	}
	if fourth := ts(); fourth != first+OpusFrameTicks {
		t.Fatalf("new frame did not start a new run: %d", fourth-first)
	}
}

func mustWrap(t *testing.T, aead interface {
	Seal([]byte, []byte, []byte, []byte) []byte
	Open([]byte, []byte, []byte, []byte) ([]byte, error)
	NonceSize() int
	Overhead() int
}, payload []byte, cfg *Config, st *State) []byte {
	t.Helper()
	wire, err := Wrap(aead, payload, cfg, st, nil)
	if err != nil {
		t.Fatal(err)
	}
	return wire
}
