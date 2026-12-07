package server

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"
	"time"
)

func TestProfileStatusReturnsDeviceCountAndExpiry(t *testing.T) {
	expiry := time.Now().Add(48 * time.Hour).Unix()
	withTestDB(t, &Database{
		Passwords: map[string]*PasswordEntry{
			"current": {DeviceIDs: []string{"phone", "tv"}, MaxDevices: 3, ExpiresAt: expiry},
			"legacy":  {DeviceID: "phone", ExpiresAt: expiry},
		},
		Devices: map[string]*ClientDevice{
			"phone": {DeviceName: "Android", PrivKey: "private-device-key"},
		},
	}, func() {
		for _, test := range []struct {
			password string
			count    int
		}{
			{"current", 2},
			{"legacy", 1},
		} {
			t.Run(test.password, func(t *testing.T) {
				body := url.Values{"password": {test.password}, "device_id": {"phone"}}
				req := httptest.NewRequest(http.MethodPost, "/api/profile/status", strings.NewReader(body.Encode()))
				req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
				w := httptest.NewRecorder()
				handleAPIProfileStatus(w, req)
				var status struct {
					Bound          int   `json:"bound_devices"`
					Expires        int64 `json:"expires_at"`
					Current        bool  `json:"is_current_bound"`
					TeamsCallQueue bool  `json:"teams_call_queue"`
				}
				if err := json.Unmarshal(w.Body.Bytes(), &status); err != nil || w.Code != http.StatusOK {
					t.Fatalf("status=%d, body=%s, parse error=%v", w.Code, w.Body, err)
				}
				if status.Expires != expiry || status.Bound != test.count || !status.Current || !status.TeamsCallQueue {
					t.Fatalf("unexpected subscription status: %+v", status)
				}
				if strings.Contains(w.Body.String(), "private-device-key") {
					t.Fatal("subscription status exposed a private device key")
				}
			})
		}
	})
}
