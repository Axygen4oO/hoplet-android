package server

import (
	"context"
	"net"
	"testing"
	"time"

	"github.com/pion/dtls/v3"
	"github.com/pion/dtls/v3/pkg/crypto/selfsign"
)

type relayTestConn struct {
	net.Conn
	remote net.Addr
}

func (c relayTestConn) RemoteAddr() net.Addr { return c.remote }

func TestNormalRelaySharesWireGuardSocketAndDistributesReplies(t *testing.T) {
	const password = "test-relay-password"
	const deviceID = "test-relay-device"
	withTestDB(t, &Database{
		Passwords: map[string]*PasswordEntry{password: {DeviceIDs: []string{deviceID}}},
		Devices:   map[string]*ClientDevice{deviceID: {PubKey: "test-wg-key", IP: "10.66.66.2"}},
	}, func() {
		upstream, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
		if err != nil {
			t.Fatal(err)
		}
		defer upstream.Close()
		if err := upstream.SetDeadline(time.Now().Add(5 * time.Second)); err != nil {
			t.Fatal(err)
		}
		pool := &wireGuardRelayPool{endpoint: upstream.LocalAddr().String()}
		ctx, cancel := context.WithCancel(context.Background())
		var handlers []<-chan struct{}
		defer func() {
			cancel()
			for _, done := range handlers {
				select {
				case <-done:
				case <-time.After(time.Second):
					t.Error("relay handler did not exit")
				}
			}
		}()
		start := func(port int) net.Conn {
			t.Helper()
			server, client := net.Pipe()
			t.Cleanup(func() { _ = client.Close() })
			wrapped := relayTestConn{server, &net.UDPAddr{IP: net.IPv4(192, 0, 2, 1), Port: port}}
			binding := wrapConnectionBindingID(wrapped.LocalAddr(), wrapped.RemoteAddr())
			wrapCredentialBindings.Store(binding, "pass:"+wrapKeyID(password))
			done := make(chan struct{})
			handlers = append(handlers, done)
			go func() {
				defer close(done)
				defer wrapped.Close()
				defer wrapCredentialBindings.Delete(binding)
				handleConn(ctx, wrapped, pool.endpoint, nil, nil, pool)
			}()
			_ = client.SetDeadline(time.Now().Add(5 * time.Second))
			if _, err := client.Write([]byte("AUTH:" + deviceID + "|" + password)); err != nil {
				t.Fatal(err)
			}
			return client
		}
		send := func(client net.Conn, payload string) *net.UDPAddr {
			t.Helper()
			if _, err := client.Write([]byte(payload)); err != nil {
				t.Fatal(err)
			}
			buf := make([]byte, 64)
			n, from, err := upstream.ReadFromUDP(buf)
			if err != nil || string(buf[:n]) != payload {
				t.Fatalf("WireGuard received %q: %v", buf[:n], err)
			}
			return from
		}
		read := func(client net.Conn, payload string) {
			t.Helper()
			buf := make([]byte, 64)
			n, err := client.Read(buf)
			if err != nil || string(buf[:n]) != payload {
				t.Fatalf("relay got %q, want %q: %v", buf[:n], payload, err)
			}
		}

		first := start(6501)
		firstAddr := send(first, "uplink-first")
		second := start(6502)
		secondAddr := send(second, "uplink-second")
		if firstAddr.String() != secondAddr.String() {
			t.Fatalf("one device used two upstream sockets, %s and %s", firstAddr, secondAddr)
		}
		if _, err := upstream.WriteToUDP([]byte("reply-first"), firstAddr); err != nil {
			t.Fatal(err)
		}
		read(first, "reply-first")
		if _, err := upstream.WriteToUDP([]byte("reply-second"), secondAddr); err != nil {
			t.Fatal(err)
		}
		read(second, "reply-second")
		_ = second.Close()
		select {
		case <-handlers[1]:
		case <-time.After(time.Second):
			t.Fatal("disconnected relay handler did not exit")
		}
		if addr := send(first, "uplink-survivor"); addr.String() != firstAddr.String() {
			t.Fatal("closing one relay changed the surviving WireGuard endpoint")
		}
		_ = first.Close()
		select {
		case <-handlers[0]:
		case <-time.After(time.Second):
			t.Fatal("last relay handler did not exit")
		}
		pool.mu.Lock()
		remaining := len(pool.sessions)
		pool.mu.Unlock()
		if remaining != 0 {
			t.Fatalf("last relay left %d upstream sessions open", remaining)
		}
	})
}

func TestNormalDTLSCarriesAuthenticatedRelayIdentity(t *testing.T) {
	const password = "test-dtls-password"
	const deviceID = "test-dtls-device"
	keys := newWrapKeyStore()
	if err := keys.AddPassword(password); err != nil {
		t.Fatal(err)
	}
	withTestDB(t, &Database{
		Passwords: map[string]*PasswordEntry{password: {DeviceIDs: []string{deviceID}}},
		Devices:   map[string]*ClientDevice{deviceID: {PubKey: "test-dtls-wg-key", IP: "10.66.66.3"}},
	}, func() {
		wrapped, err := listenWrapped(&net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)}, keys)
		if err != nil {
			t.Fatal(err)
		}
		defer wrapped.Close()
		cert, err := selfsign.GenerateSelfSigned()
		if err != nil {
			t.Fatal(err)
		}
		listener, err := dtls.NewListenerWithOptions(
			wrapped,
			dtls.WithCertificates(cert),
			dtls.WithCipherSuites(dtls.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256),
			dtls.WithConnectionIDGenerator(dtls.RandomCIDGenerator(8)),
		)
		if err != nil {
			t.Fatal(err)
		}
		defer listener.Close()

		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		udp, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
		if err != nil {
			t.Fatal(err)
		}
		defer udp.Close()
		key, err := deriveWrapKey(password)
		if err != nil {
			t.Fatal(err)
		}
		clientTransport := &wrapPacketConn{
			inner: udp, key: key, keys: keys, selected: 1,
		}
		client, err := dtls.Client(clientTransport, listener.Addr(), &dtls.Config{
			InsecureSkipVerify:    true,
			CipherSuites:          []dtls.CipherSuiteID{dtls.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256},
			ConnectionIDGenerator: dtls.OnlySendCIDGenerator(),
		})
		if err != nil {
			t.Fatal(err)
		}
		defer client.Close()

		type result struct {
			identity wireGuardRelayKey
			valid    bool
			err      error
		}
		received := make(chan result, 1)
		go func() {
			c, err := listener.Accept()
			if err != nil {
				received <- result{err: err}
				return
			}
			defer c.Close()
			if err = c.(*dtls.Conn).HandshakeContext(ctx); err != nil {
				received <- result{err: err}
				return
			}
			identity, valid := wireGuardRelayIdentity(c, deviceID, password)
			if _, mismatched := wireGuardRelayIdentity(c, deviceID, "different-password"); mismatched {
				valid = false
			}
			received <- result{identity: identity, valid: valid}
		}()
		if err := client.HandshakeContext(ctx); err != nil {
			t.Fatal(err)
		}
		select {
		case got := <-received:
			if got.err != nil || !got.valid || got.identity.deviceID != deviceID || got.identity.publicKey != "test-dtls-wg-key" {
				t.Fatalf("DTLS did not preserve the authenticated relay identity: %v, %v", got.valid, got.err)
			}
		case <-ctx.Done():
			t.Fatal(ctx.Err())
		}
	})
}
