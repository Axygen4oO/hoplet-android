package server

import (
	"net"
	"slices"
	"strings"
)

// handleTransportProbe validates a profile without allocating a VPN address or binding a device.
func handleTransportProbe(conn net.Conn, first string) bool {
	payload, ok := strings.CutPrefix(first, "PROBE:")
	if !ok {
		return false
	}
	deviceID, password, ok := strings.Cut(payload, "|")
	if !ok {
		return true
	}
	response := "READY_OK"
	if reason := transportAccessDenial(conn, deviceID, password); reason != "" {
		response = "DENIED:" + reason
	}
	_, _ = conn.Write([]byte(response))
	return true
}

func transportAccessDenial(conn net.Conn, deviceID, password string) string {
	if password == "" || !connectionCredentialMatches(conn, password) {
		return "wrong_password"
	}
	dbMutex.Lock()
	defer dbMutex.Unlock()
	if password == db.MainPassword {
		return ""
	}
	entry := db.Passwords[password]
	if entry == nil {
		return "wrong_password"
	}
	if isPasswordExpired(entry) {
		return "expired"
	}
	if entry.IsDeactivated {
		return "deactivated"
	}
	ids := entry.DeviceIDs
	if len(ids) == 0 && entry.DeviceID != "" {
		ids = []string{entry.DeviceID}
	}
	if len(ids) >= max(1, entry.MaxDevices) && !slices.Contains(ids, deviceID) {
		return "device_mismatch"
	}
	return ""
}
