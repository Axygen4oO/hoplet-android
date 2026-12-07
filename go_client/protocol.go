package main

import (
	"context"
	"fmt"
	"net"
	"strconv"
	"strings"
	"time"
)

const configResponseTimeout = 45 * time.Second

func fatalAuthError(reason string) error {
	switch reason {
	case "wrong_password":
		return fmt.Errorf("FATAL_AUTH: неверный пароль подключения")
	case "expired":
		return fmt.Errorf("FATAL_AUTH: срок действия пароля истёк")
	case "device_mismatch":
		return fmt.Errorf("FATAL_AUTH: пароль привязан к другому устройству")
	default:
		return fmt.Errorf("FATAL_AUTH: доступ запрещён (%s)", reason)
	}
}

// RequestConfig запрашивает WireGuard конфиг через DTLS-соединение.
func RequestConfig(ctx context.Context, conn net.Conn, localPort, deviceID, password string, timeout time.Duration) (string, error) {
	payload := fmt.Sprintf("GETCONF:%s|%s|%s", localPort, deviceID, password)
	resp, err := exchangeConfig(ctx, conn, payload, "GETCONF", timeout)
	if err != nil {
		return "", err
	}

	if resp == "NOCONF" {
		return "", nil
	}

	if strings.HasPrefix(resp, "DENIED:") {
		return "", fatalAuthError(strings.TrimPrefix(resp, "DENIED:"))
	}

	return resp, nil
}

// SendAuth отправляет команду авторизации, чтобы сервер мог связать соединение с устройством
func SendAuth(conn net.Conn, deviceID, password string) error {
	payload := fmt.Sprintf("AUTH:%s|%s", deviceID, password)
	if _, err := conn.Write([]byte(payload)); err != nil {
		return fmt.Errorf("отправка AUTH: %w", err)
	}
	return nil
}

func RequestRawConfig(ctx context.Context, conn net.Conn, deviceID, password string, timeout time.Duration) (ip, dnsCSV string, mtu int, err error) {
	payload := fmt.Sprintf("GETCONF_RAW:%s|%s", deviceID, password)
	resp, err := exchangeConfig(ctx, conn, payload, "GETCONF_RAW", timeout)
	if err != nil {
		return "", "", 0, err
	}

	if resp == "NOCONF" {
		return "", "", 0, nil
	}
	if strings.HasPrefix(resp, "DENIED:") {
		return "", "", 0, fatalAuthError(strings.TrimPrefix(resp, "DENIED:"))
	}
	if !strings.HasPrefix(resp, "RAWCONF:") {
		return "", "", 0, fmt.Errorf("неожиданный ответ RAWCONF: %q", resp)
	}
	parts := strings.Split(strings.TrimPrefix(resp, "RAWCONF:"), "|")
	if len(parts) != 3 {
		return "", "", 0, fmt.Errorf("некорректный формат RAWCONF: %q", resp)
	}
	mtuVal, convErr := strconv.Atoi(strings.TrimSpace(parts[2]))
	if convErr != nil {
		return "", "", 0, fmt.Errorf("некорректный MTU в RAWCONF: %q", parts[2])
	}
	rawDiagf("[RAW] RAWCONF received")
	return strings.TrimSpace(parts[0]), strings.TrimSpace(parts[1]), mtuVal, nil
}

func exchangeConfig(ctx context.Context, conn net.Conn, payload, command string, timeout time.Duration) (string, error) {
	if err := conn.SetDeadline(time.Now().Add(timeout)); err != nil {
		return "", fmt.Errorf("установка дедлайна %s: %w", command, err)
	}
	stop := context.AfterFunc(ctx, func() { _ = conn.SetDeadline(time.Now()) })
	defer func() {
		if stop() {
			_ = conn.SetDeadline(time.Time{})
		}
	}()
	if err := ctx.Err(); err != nil {
		return "", err
	}
	if _, err := conn.Write([]byte(payload)); err != nil {
		return "", fmt.Errorf("отправка %s: %w", command, err)
	}
	if command == "GETCONF_RAW" {
		rawDiagf("[RAW] GETCONF_RAW sent")
	}
	b := make([]byte, 4096)
	n, err := conn.Read(b)
	if err != nil {
		return "", fmt.Errorf("чтение ответа %s: %w", command, err)
	}
	return string(b[:n]), nil
}

// requestReady measures a control round trip on the selected transport.
func requestReady(ctx context.Context, conn net.Conn, command string, timeout time.Duration) (int64, error) {
	start := time.Now()
	response, err := exchangeConfig(ctx, conn, command, "READY", timeout)
	if err != nil {
		return 0, err
	}
	if reason, denied := strings.CutPrefix(response, "DENIED:"); denied {
		return 0, fatalAuthError(reason)
	}
	if response != "READY_OK" {
		return 0, fmt.Errorf("неожиданный ответ проверки транспорта")
	}
	return time.Since(start).Milliseconds(), nil
}
