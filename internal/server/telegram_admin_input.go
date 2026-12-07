package server

import (
	"fmt"
	"strconv"
	"strings"
	"time"

	"golang.zx2c4.com/wireguard/device"
)

func handleTelegramAdminMessage(token string, adminID int64, cmd string, wgDev *device.Device) {
	if handleCommand(token, adminID, cmd, wgDev) {
		return
	}
	if strings.HasPrefix(cmd, "/") {
		sendTelegramPlain(token, adminID, "Откройте /panel или отмените текущее действие через /cancel.", nil)
		return
	}
	if handleTelegramInput(token, adminID, cmd, wgDev) {
		return
	}
	if tgState.WaitingExtendDays {
		days, err := strconv.Atoi(cmd)
		if err != nil || days <= 0 {
			sendTelegram(token, adminID, "❌ Введите положительное число дней.", nil)
			return
		}

		tgState.WaitingExtendDays = false

		dbMutex.Lock()
		if entry, ok := db.Passwords[tgState.TargetPassword]; ok && entry != nil {
			previous := snapshotSubscriptionState(entry)

			now := time.Now().Unix()

			if entry.ExpiresAt < now {
				entry.ExpiresAt = now
			}

			entry.ExpiresAt += int64(days * 24 * 3600)
			recordSubscriptionTransitionLocked(tgState.TargetPassword, previous, snapshotSubscriptionState(entry), time.Now())

			saveDBLocked()
		}
		dbMutex.Unlock()

		sendTelegram(
			token,
			adminID,
			fmt.Sprintf("✅ Подписка продлена на %d дней.", days),
			nil,
		)

		tgState.TargetPassword = ""
		return
	}

	if tgState.WaitingSetDays {
		days, err := strconv.Atoi(cmd)
		if err != nil || days < 0 {
			sendTelegram(token, adminID, "❌ Введите число дней.", nil)
			return
		}

		tgState.WaitingSetDays = false

		dbMutex.Lock()
		if entry, ok := db.Passwords[tgState.TargetPassword]; ok && entry != nil {
			previous := snapshotSubscriptionState(entry)
			entry.ExpiresAt = time.Now().Add(time.Duration(days) * 24 * time.Hour).Unix()
			recordSubscriptionTransitionLocked(tgState.TargetPassword, previous, snapshotSubscriptionState(entry), time.Now())
			saveDBLocked()
		}
		dbMutex.Unlock()

		sendTelegram(
			token,
			adminID,
			fmt.Sprintf("✅ Остаток установлен: %d дней.", days),
			nil,
		)

		tgState.TargetPassword = ""
		return
	}
}
