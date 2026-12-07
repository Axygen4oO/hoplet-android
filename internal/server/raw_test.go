package server

import (
	"bytes"
	"context"
	"net"
	"os"
	"path/filepath"
	"testing"
	"time"
)

type fakeRawTUN struct {
	writes   chan []byte
	writeErr error
}

func (f *fakeRawTUN) Read([]byte) (int, error) { return 0, os.ErrClosed }
func (f *fakeRawTUN) Write(p []byte) (int, error) {
	if f.writes != nil {
		f.writes <- append([]byte(nil), p...)
	}
	if f.writeErr != nil {
		return 0, f.writeErr
	}
	return len(p), nil
}
func (f *fakeRawTUN) Close() error { return nil }

func resetRawTestState(t *testing.T) {
	oldDB, oldFile := db, dbFile
	oldStats := snapshotRawStats()
	db = &Database{MainPassword: "secret", Passwords: map[string]*PasswordEntry{}, Devices: map[string]*ClientDevice{}}
	dbFile = filepath.Join(t.TempDir(), "db.json")
	rawStats.reset()
	t.Cleanup(func() {
		db, dbFile = oldDB, oldFile
		rawStats.reset()
		rawStats.sessionsCreated.Store(oldStats["sessions_created"])
		rawStats.sessionsClosed.Store(oldStats["sessions_closed"])
		rawStats.getConfRawReceived.Store(oldStats["getconf_raw_received"])
		rawStats.authenticated.Store(oldStats["authenticated"])
		rawStats.packetsReceived.Store(oldStats["packets_received"])
		rawStats.packetsInjected.Store(oldStats["packets_injected"])
		rawStats.packetInjectErrors.Store(oldStats["packet_inject_errors"])
		rawStats.packetsDropped.Store(oldStats["packets_dropped"])
		rawStats.sessionLookupHit.Store(oldStats["session_lookup_hit"])
		rawStats.rawIPSessionMiss.Store(oldStats["rawip_session_miss"])
		rawStats.repliesReceived.Store(oldStats["replies_received"])
		rawStats.repliesSent.Store(oldStats["replies_sent"])
		rawStats.repliesDropped.Store(oldStats["replies_dropped"])
		rawStats.unexpectedFirst.Store(oldStats["unexpected_first_packet"])
	})
}
func ipv4(src, dst string) []byte {
	p := make([]byte, 20)
	p[0] = 0x45
	copy(p[12:16], net.ParseIP(src).To4())
	copy(p[16:20], net.ParseIP(dst).To4())
	return p
}

func TestRawControlAndKeepalive(t *testing.T) {
	k, d, p, ok := parseRawControlPacket([]byte("GETCONF_RAW:dev|pw"))
	if !ok || k != "GETCONF_RAW" || d != "dev" || p != "pw" {
		t.Fatalf("parse=%q %q %q %v", k, d, p, ok)
	}
	if !isRawKeepalive([]byte{0xff, 1}) || !isRawDisconnectPacket([]byte("DISCONNECT_RAW:dev")) {
		t.Fatal("control detection failed")
	}
}

func TestConnectionCredentialMatchesMainWrapKey(t *testing.T) {
	resetRawTestState(t)
	server, client := net.Pipe()
	defer server.Close()
	defer client.Close()
	bindingID := wrapConnectionBindingID(server.LocalAddr(), server.RemoteAddr())
	if bindingID == "" {
		t.Fatal("missing test connection binding")
	}
	wrapCredentialBindings.Store(bindingID, "main")
	t.Cleanup(func() { wrapCredentialBindings.Delete(bindingID) })
	if !connectionCredentialMatches(server, "secret") {
		t.Fatal("main password must match the dedicated main WRAP key id")
	}
	if connectionCredentialMatches(server, "not-secret") {
		t.Fatal("different password must not match the main WRAP key id")
	}
}

func TestRawHandleConnAuthorFlow(t *testing.T) {
	resetRawTestState(t)
	tun := &fakeRawTUN{writes: make(chan []byte, 1)}
	r := &rawRouter{file: tun, sessions: map[string]*downlinkGroup{}}
	server, client := net.Pipe()
	defer client.Close()
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	done := make(chan struct{})
	go func() { defer close(done); handleConnRaw(ctx, server, r) }()
	if _, err := client.Write([]byte("GETCONF_RAW:dev1|secret")); err != nil {
		t.Fatal(err)
	}
	resp := make([]byte, 128)
	_ = client.SetReadDeadline(time.Now().Add(time.Second))
	n, err := client.Read(resp)
	if err != nil || !bytes.HasPrefix(resp[:n], []byte("RAWCONF:")) {
		t.Fatalf("RAWCONF: %q %v", resp[:n], err)
	}
	var ip string
	deadline := time.Now().Add(time.Second)
	for ip == "" && time.Now().Before(deadline) {
		r.mu.RLock()
		for x := range r.sessions {
			ip = x
		}
		r.mu.RUnlock()
		if ip == "" {
			time.Sleep(time.Millisecond * 5)
		}
	}
	if ip == "" {
		t.Fatal("session not registered")
	}
	if _, err := client.Write(ipv4(ip, "1.1.1.1")); err != nil {
		t.Fatal(err)
	}
	select {
	case pkt := <-tun.writes:
		if !bytes.Equal(pkt, ipv4(ip, "1.1.1.1")) {
			t.Fatalf("uplink=%v", pkt)
		}
	case <-time.After(time.Second):
		t.Fatal("no uplink packet written to TUN")
	}
	cancel()
	select {
	case <-done:
	case <-time.After(time.Second):
		t.Fatal("handler did not stop")
	}
}

func TestRawRoundRobinWorkers(t *testing.T) {
	resetRawTestState(t)
	first := &downlinkWorker{sendCh: make(chan downlinkPacket, 2)}
	second := &downlinkWorker{sendCh: make(chan downlinkPacket, 1)}
	const ip = "10.0.0.2"
	r := &rawRouter{sessions: map[string]*downlinkGroup{
		ip: {workers: []*downlinkWorker{first, second}},
	}}
	pkt := make([]byte, 1200)
	for i := 0; i < 4; i++ {
		pkt[0] = byte(i + 1)
		if !r.routeDownlink(ip, pkt) {
			t.Fatal("downlink session missing")
		}
	}
	if len(first.sendCh) != 2 || len(second.sendCh) != 1 {
		t.Fatal("full worker did not fall back to the other queue")
	}
	for _, worker := range []*downlinkWorker{first, second} {
		for len(worker.sendCh) > 0 {
			packet := <-worker.sendCh
			downlinkBufferPool.Put(packet.buffer)
		}
	}
	if got := rawStats.repliesDropped.Load(); got != 1 {
		t.Fatalf("drops=%d, want one packet dropped after both queues filled", got)
	}
}

func TestRawRouterMiss(t *testing.T) {
	r := &rawRouter{sessions: map[string]*downlinkGroup{}}
	if r.routeDownlink("10.0.0.9", make([]byte, 100)) {
		t.Fatal("expected miss")
	}
	if extractIPv4Dst([]byte{1, 2}) != "" {
		t.Fatal("invalid packet accepted")
	}
}
