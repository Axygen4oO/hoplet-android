package server

import (
	"crypto/sha256"
	"net/http"
	"slices"
	"sync"
	"time"

	"github.com/google/uuid"
)

const (
	teamsQueuePollAfter = "2"
	teamsQueueExpiry    = 20 * time.Second
	teamsQueueCapacity  = 2048
)

type teamsQueueDevice struct {
	subscription [32]byte
	deviceID     string
}

type teamsQueueRequest struct {
	device teamsQueueDevice
	id     string
}

type teamsQueueEntry struct {
	request teamsQueueRequest
	expires time.Time
}

type teamsCallQueue struct {
	mu       sync.Mutex
	interval time.Duration
	nextSlot time.Time
	waiting  []teamsQueueEntry
	grants   map[teamsQueueRequest]time.Time
}

func newTeamsCallQueue(interval time.Duration) *teamsCallQueue {
	return &teamsCallQueue{interval: interval, grants: make(map[teamsQueueRequest]time.Time)}
}

func (q *teamsCallQueue) acquire(now time.Time, request teamsQueueRequest) bool {
	q.mu.Lock()
	defer q.mu.Unlock()

	q.waiting = slices.DeleteFunc(q.waiting, func(entry teamsQueueEntry) bool {
		return !now.Before(entry.expires)
	})
	for grant, expires := range q.grants {
		if !now.Before(expires) {
			delete(q.grants, grant)
		}
	}
	if _, ok := q.grants[request]; ok {
		return true // A lost response must not consume a second slot.
	}

	index := slices.IndexFunc(q.waiting, func(entry teamsQueueEntry) bool {
		return entry.request.device == request.device
	})
	entry := teamsQueueEntry{request: request, expires: now.Add(teamsQueueExpiry)}
	if index >= 0 {
		if q.waiting[index].request.id != request.id {
			return false
		}
		q.waiting[index] = entry
	} else if len(q.waiting) < teamsQueueCapacity {
		index = len(q.waiting)
		q.waiting = append(q.waiting, entry)
	}
	if index != 0 || now.Before(q.nextSlot) {
		return false
	}

	q.waiting = slices.Delete(q.waiting, 0, 1)
	q.nextSlot = now.Add(q.interval)
	q.grants[request] = now.Add(teamsQueueExpiry)
	return true
}

func canQueueTeamsCall(password, deviceID string) bool {
	dbMutex.Lock()
	defer dbMutex.Unlock()

	if db.MainPassword != "" && password == db.MainPassword {
		return true
	}
	entry := db.Passwords[password]
	if entry == nil || entry.IsDeactivated || isPasswordExpired(entry) {
		return false
	}

	bound := entry.DeviceIDs
	if len(bound) == 0 && entry.DeviceID != "" && entry.DeviceID != "multi" {
		bound = []string{entry.DeviceID}
	}
	return slices.Contains(bound, deviceID) || len(bound) < max(1, entry.MaxDevices)
}

func (q *teamsCallQueue) handle(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		w.Header().Set("Allow", http.MethodPost)
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}
	r.Body = http.MaxBytesReader(w, r.Body, 4096)
	if err := r.ParseForm(); err != nil {
		http.Error(w, "invalid form", http.StatusBadRequest)
		return
	}
	password, deviceID, requestID := r.PostForm.Get("password"), r.PostForm.Get("device_id"), r.PostForm.Get("request_id")
	if password == "" || deviceID == "" || len(deviceID) > 128 || len(requestID) != 36 || uuid.Validate(requestID) != nil {
		http.Error(w, "invalid queue request", http.StatusBadRequest)
		return
	}
	if !canQueueTeamsCall(password, deviceID) {
		http.Error(w, "access denied", http.StatusForbidden)
		return
	}
	w.Header().Set("Cache-Control", "no-store")
	request := teamsQueueRequest{device: teamsQueueDevice{sha256.Sum256([]byte(password)), deviceID}, id: requestID}
	if q.acquire(time.Now(), request) {
		w.WriteHeader(http.StatusNoContent)
		return
	}
	w.Header().Set("Retry-After", teamsQueuePollAfter)
	http.Error(w, "call queue busy", http.StatusTooManyRequests)
}
