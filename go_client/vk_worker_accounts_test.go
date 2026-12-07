package main

import (
	"context"
	"encoding/base64"
	"encoding/json"
	"strconv"
	"testing"
	"time"
)

func TestWorkerTurnResultsAreRoutedByRequest(t *testing.T) {
	first := make(chan turnCredsPayload, 1)
	second := make(chan turnCredsPayload, 1)
	pendingWorkerTurnRequests.Store("first-test-request", first)
	pendingWorkerTurnRequests.Store("second-test-request", second)
	t.Cleanup(func() {
		pendingWorkerTurnRequests.Delete("first-test-request")
		pendingWorkerTurnRequests.Delete("second-test-request")
	})
	response, err := json.Marshal(turnCredsPayload{User: "worker-two", Pass: "test", URLs: []string{"turn:127.0.0.1:3478"}})
	if err != nil {
		t.Fatal(err)
	}
	encoded := base64.StdEncoding.EncodeToString(response)
	handleWorkerTurnResult("second-test-request|" + encoded)
	handleWorkerTurnResult("second-test-request|" + encoded)
	select {
	case got := <-second:
		if got.User != "worker-two" {
			t.Fatalf("got wrong credentials: user %q", got.User)
		}
	default:
		t.Fatal("second worker did not receive its credentials")
	}
	if len(first) != 0 || len(second) != 0 {
		t.Fatal("received cross-account or duplicate response")
	}
	handleWorkerTurnResult("first-test-request|error")
	select {
	case got := <-first:
		if got.User != "" {
			t.Fatal("failed login yielded usable credentials")
		}
	default:
		t.Fatal("first worker did not receive the login failure")
	}
}

func TestWorkerAccountFailureLetsNextGroupStart(t *testing.T) {
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	params := &TurnParams{VKWorkerAccounts: true, Hashes: []string{"test-call"}}
	nextReady := make(chan bool, 1)
	done := make(chan struct{})
	var pause int32
	request := strconv.FormatUint(workerTurnRequestID.Load()+1, 10)
	go func() {
		defer close(done)
		WorkerGroup(ctx, 1, 0, params, nil, nil, "9000", true, nil,
			[]int{1}, &pause, "device", "", nil, nil, nextReady, cancel)
	}()

	ticker := time.NewTicker(time.Millisecond)
	defer ticker.Stop()
	for {
		if _, ok := pendingWorkerTurnRequests.Load(request); ok {
			handleWorkerTurnResult(request + "|error")
			break
		}
		select {
		case <-ticker.C:
		case <-ctx.Done():
			t.Fatal("first group did not request authorization")
		}
	}
	select {
	case <-done:
	case <-ctx.Done():
		t.Fatal("failed group did not finish")
	}
	select {
	case ready := <-nextReady:
		if !ready {
			t.Fatal("account failure blocked the next group")
		}
	default:
		t.Fatal("the next group was left waiting after authorization failed")
	}
	if ctx.Err() != nil || params.workerConfigClaimed.Load() {
		t.Fatal("failed authorization prevented another group from requesting configuration")
	}
}
