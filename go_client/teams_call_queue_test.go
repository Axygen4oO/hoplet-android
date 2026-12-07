package main

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"net/url"
	"sync/atomic"
	"testing"
	"time"
)

func TestTeamsQueueRetriesWithSameRequestID(t *testing.T) {
	var requests atomic.Int32
	form := url.Values{"request_id": {"same-request"}, "device_id": {"phone"}, "password": {"test"}}
	server := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if err := r.ParseForm(); err != nil || r.PostForm.Encode() != form.Encode() {
			t.Errorf("unexpected form on request %d", requests.Load()+1)
			w.WriteHeader(http.StatusBadRequest)
			return
		}
		if requests.Add(1) == 1 {
			w.Header().Set("Retry-After", "2")
			w.WriteHeader(http.StatusTooManyRequests)
			return
		}
		w.WriteHeader(http.StatusNoContent)
	}))
	defer server.Close()
	ctx, cancel := context.WithTimeout(context.Background(), 8*time.Second)
	defer cancel()
	start := time.Now()
	if err := waitForTeamsQueue(ctx, server.Client(), server.URL, form.Encode()); err != nil {
		t.Fatal(err)
	}
	if requests.Load() != 2 || time.Since(start) < 2*time.Second {
		t.Fatal("queue request did not wait before polling")
	}
}

func TestTeamsQueueWaitCanBeCanceled(t *testing.T) {
	server := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Retry-After", "180")
		w.WriteHeader(http.StatusTooManyRequests)
	}))
	defer server.Close()
	ctx, cancel := context.WithTimeout(context.Background(), time.Second)
	defer cancel()
	if err := waitForTeamsQueue(ctx, server.Client(), server.URL, ""); !errors.Is(err, context.DeadlineExceeded) {
		t.Fatalf("canceled wait returned %v", err)
	}
}
