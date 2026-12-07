package main

import (
	"crypto/cipher"
	"fmt"
	"golang.org/x/crypto/chacha20poly1305"
	"sync"
	"wg-turn-client/internal/rtp"
)

var aeadCache sync.Map

func getAEAD(key []byte) (cipher.AEAD, error) {
	if len(key) != wrapKeyLen {
		return nil, fmt.Errorf("obfs: key must be %d bytes", wrapKeyLen)
	}
	keyStr := string(key)
	if val, ok := aeadCache.Load(keyStr); ok {
		return val.(cipher.AEAD), nil
	}
	aead, err := chacha20poly1305.New(key)
	if err != nil {
		return nil, err
	}
	aeadCache.Store(keyStr, aead)
	return aead, nil
}

// ─── Configuration ───

// ObfsConfig holds per-session obfuscation parameters.

type ObfsConfig = rtp.Config
type ObfsState = rtp.State
type replayWindow = rtp.ReplayWindow

var NewObfsConfig = rtp.NewConfig
var NewObfsState = rtp.NewState
var obfsIsRTPPacket = rtp.IsPacket
var obfsBuildNonce = rtp.Nonce
var obfsHasExtension = rtp.HasExtension
var obfsPeerAcceptsDual = rtp.PeerAcceptsDual
var obfsPeerWantsExtension = rtp.PeerWantsExtension
var obfsPartnerSSRC = rtp.PartnerSSRC

func obfsWrapPacket(key, payload []byte, cfg *ObfsConfig, state *ObfsState) ([]byte, error) {
	return obfsWrapPacketInto(key, payload, cfg, state, nil)
}

func obfsWrapPacketInto(key, payload []byte, cfg *ObfsConfig, state *ObfsState, dst []byte) ([]byte, error) {
	aead, err := getAEAD(key)
	if err != nil {
		return nil, err
	}
	return rtp.Wrap(aead, payload, cfg, state, dst)
}
func obfsUnwrapPacket(key, wire, dst []byte) (int, error) {
	aead, err := getAEAD(key)
	if err != nil {
		return 0, err
	}
	return rtp.Unwrap(aead, wire, dst)
}

func newOfferingObfs(mode string) (*ObfsConfig, *ObfsState, error) {
	cfg, err := NewObfsConfig(mode)
	if err != nil {
		return nil, nil, err
	}
	state, err := NewObfsState()
	if err != nil {
		return nil, nil, err
	}
	state.OfferExtension()
	return cfg, state, nil
}

func negotiateRTP(s *ObfsState, key []byte, cfg *ObfsConfig, wire []byte) {
	if !obfsHasExtension(wire) {
		return
	}
	s.EnableExtension()
	if cfg.Unified && obfsPeerAcceptsDual(wire) {
		s.EnableDual(key, cfg.SSRC)
	}
}

var normalizeObfsMode = rtp.NormalizeMode
