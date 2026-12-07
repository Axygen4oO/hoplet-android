package server

import (
	"fmt"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"
	"time"

	"github.com/google/uuid"
)

func TestTeamsCallQueuePacesSixRoundsAcrossOneHundredDevices(t *testing.T) {
	const devices = 100
	const interval = 2 * time.Second
	q := newTeamsCallQueue(interval)
	now := time.Now()
	var requests [devices]teamsQueueRequest
	var grants [devices]int
	for device := range requests {
		requests[device] = teamsQueueRequest{
			device: teamsQueueDevice{deviceID: fmt.Sprint(device)},
			id:     uuid.NewString(),
		}
	}

	for slot := 0; slot < devices*6; slot++ {
		want := slot % devices
		for device, request := range requests {
			got := q.acquire(now, request)
			expectGrant := device == want
			if got != expectGrant {
				t.Fatalf("slot %d device %d: granted=%v, want %v", slot, device, got, expectGrant)
			}
			if got {
				grants[device]++
				if !q.acquire(now, request) {
					t.Fatal("retry lost the original grant")
				}
			}
		}
		requests[want].id = uuid.NewString()
		if q.acquire(now.Add(interval/2), requests[want]) {
			t.Fatalf("slot %d: second grant inside interval", slot)
		}
		now = now.Add(interval)
	}
	for device, count := range grants {
		if count != 6 {
			t.Fatalf("device %d received %d permissions", device, count)
		}
	}
}

func TestTeamsCallQueueDropsAbandonedRequest(t *testing.T) {
	q := newTeamsCallQueue(time.Second)
	now := time.Now()
	request := func(id string) teamsQueueRequest {
		return teamsQueueRequest{device: teamsQueueDevice{deviceID: id}, id: uuid.NewString()}
	}
	first, abandoned, next := request("first"), request("abandoned"), request("next")
	if !q.acquire(now, first) || q.acquire(now, abandoned) || q.acquire(now, next) {
		t.Fatal("unexpected admission during the first interval")
	}
	if q.acquire(now.Add(teamsQueueExpiry-time.Second), next) {
		t.Fatal("active request skipped the queue")
	}
	if !q.acquire(now.Add(teamsQueueExpiry), next) {
		t.Fatal("expired request blocked the next device")
	}
}

func TestTeamsCallQueueChecksSubscription(t *testing.T) {
	withTestDB(t, &Database{
		Passwords: map[string]*PasswordEntry{
			"active":  {DeviceIDs: []string{"phone"}, MaxDevices: 2},
			"legacy":  {DeviceID: "phone"},
			"blocked": {IsDeactivated: true},
			"expired": {ExpiresAt: time.Now().Add(-time.Hour).Unix()},
		},
	}, func() {
		q := newTeamsCallQueue(time.Hour)
		for _, test := range []struct {
			password, device string
			status           int
		}{
			{"unknown", "phone", http.StatusForbidden},
			{"expired", "phone", http.StatusForbidden},
			{"blocked", "phone", http.StatusForbidden},
			{"legacy", "unknown", http.StatusForbidden},
			{"legacy", "phone", http.StatusNoContent},
			{"active", "tv", http.StatusTooManyRequests},
		} {
			t.Run(test.password+"/"+test.device, func(t *testing.T) {
				form := url.Values{
					"password": {test.password}, "device_id": {test.device}, "request_id": {uuid.NewString()},
				}
				req := httptest.NewRequest(http.MethodPost, "/api/profile/status?action=teams_call_slot", strings.NewReader(form.Encode()))
				req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
				w := httptest.NewRecorder()
				q.handle(w, req)
				if w.Code != test.status {
					t.Fatalf("status = %d, want %d", w.Code, test.status)
				}
				if w.Code == http.StatusTooManyRequests && w.Header().Get("Retry-After") == "" {
					t.Fatal("busy queue returned no retry delay")
				}
			})
		}
	})
}
