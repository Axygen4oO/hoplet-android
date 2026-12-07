package main

import (
	"context"
	"io"
	"net"
	"testing"
	"time"
)

// The third value in a legacy ports triple (9000) is the local client
// listen/TUN port.  It is sent in GETCONF and later becomes the endpoint in
// the WireGuard config; it is not the server's Direct/RAW/TURN port.
func TestRequestConfigLegacyPortIsLocalListenPort(t *testing.T) {
	conn := newFakeRawConfigConn("[Interface]\nPrivateKey = key\n[Peer]\nEndpoint = 127.0.0.1:9000")

	conf, err := RequestConfig(context.Background(), conn, "9000", "legacy-device", "legacy-pass", configResponseTimeout)
	if err != nil {
		t.Fatalf("RequestConfig returned error: %v", err)
	}
	if got, want := conn.writeBuf.String(), "GETCONF:9000|legacy-device|legacy-pass"; got != want {
		t.Fatalf("unexpected GETCONF payload: got %q want %q", got, want)
	}
	if conf == "" {
		t.Fatal("expected WireGuard config")
	}
}

func TestRequestConfigStopsWaitingOnCancel(t *testing.T) {
	client, server := net.Pipe()
	defer client.Close()
	defer server.Close()
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	result := make(chan error, 1)
	go func() {
		_, err := RequestConfig(ctx, client, "9000", "device", "password", configResponseTimeout)
		result <- err
	}()
	_ = server.SetReadDeadline(time.Now().Add(time.Second))
	request := make([]byte, len("GETCONF:9000|device|password"))
	if _, err := io.ReadFull(server, request); err != nil {
		t.Fatal(err)
	}
	cancel()
	select {
	case err := <-result:
		if err == nil {
			t.Fatal("expected an error after cancellation")
		}
	case <-time.After(time.Second):
		t.Fatal("config request stayed blocked after cancellation")
	}
}
