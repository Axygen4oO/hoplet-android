package server

import (
	"fmt"
	"strconv"
	"strings"

	"github.com/google/uuid"
	"golang.zx2c4.com/wireguard/device"
)

func handleTelegramInput(
	token string,
	adminID int64,
	cmd string,
	wgDev *device.Device,
) bool {
	if handlePushInput(token, adminID, cmd) {
		return true
	}
	if handleNotificationInput(token, adminID, cmd) {
		return true
	}

	if handleAdminBulkExtendInput(token, adminID, cmd) {
		return true
	}
	if handleAdminDeviceLimitInput(token, adminID, cmd) {
		return true
	}

	if tgState.WaitingUserSearch {
		subscriptionID, ok := resolveAdminUserSearch(cmd)
		if !ok {
			sendTelegramPlain(token, adminID, "Подписка не найдена. Введите название, email, Telegram ID или идентификатор подписки.", map[string]interface{}{"inline_keyboard": [][]map[string]interface{}{telegramNavRow("panel_users")}})
			return true
		}
		tgState.WaitingUserSearch = false
		renderAdminUserCard(token, adminID, 0, false, subscriptionID)
		return true
	}

	if tgState.WaitingUserExtendDays {
		days, err := strconv.Atoi(strings.TrimSpace(cmd))
		if err != nil || days <= 0 {
			sendTelegram(
				token,
				adminID,
				"❌ Введите положительное число дней.",
				nil,
			)
			return true
		}

		subscriptionID := tgState.TargetUserSubscriptionID
		resetAdminUserCardState()

		if err := adminExtendUserSubscriptionByID(subscriptionID, int64(days)); err != nil {
			sendTelegram(token, adminID, "❌ "+err.Error(), nil)
			return true
		}

		sendTelegram(
			token,
			adminID,
			fmt.Sprintf("✅ Подписка пользователя продлена на %d дней.", days),
			nil,
		)
		renderAdminUserCard(token, adminID, 0, false, subscriptionID)
		return true
	}

	if tgState.WaitingForLabel {
		tgState.TempLabel = strings.TrimSpace(cmd)

		if tgState.TempLabel == "" {
			sendTelegram(
				token,
				adminID,
				"❌ Имя подписки не может быть пустым.",
				nil,
			)
			return true
		}
		tgState.WaitingForLabel = false

		tgState.WaitingForDevices = true
		sendTelegram(
			token,
			adminID,
			"📱 Введите количество устройств.\n\nПример:\n`1`\nили\n`3`",
			nil,
		)

		return true
	}

	if tgState.WaitingForDevices {
		maxDevs, err := strconv.Atoi(strings.TrimSpace(cmd))
		if err != nil || validateSubscriptionDeviceLimit(maxDevs) != nil {
			sendTelegram(
				token,
				adminID,
				fmt.Sprintf("Введите лимит устройств от %d до %d.", minSubscriptionDeviceLimit, maxSubscriptionDeviceLimit),
				nil,
			)
			return true
		}
		tgState.WaitingForDevices = false

		tgState.TempMaxDevs = maxDevs
		tgState.WaitingForPlan = true

		tgState.SubscriptionDraftID = uuid.NewString()
		prefix := "plan_create_" + tgState.SubscriptionDraftID + "_"
		sendTelegramPlain(token, adminID, "Выберите срок подписки.", telegramKeyboard(
			[]map[string]interface{}{telegramButton("7 дней", prefix+"week"), telegramButton("30 дней", prefix+"month"), telegramButton("90 дней", prefix+"3months")},
			telegramNavRow("panel_subs"),
		))

		return true
	}

	return false
}

func subscriptionPlanForCallback(data string) (string, bool) {
	draft, plan, ok := strings.Cut(strings.TrimPrefix(data, "plan_create_"), "_")
	if !ok || draft == "" || draft != tgState.SubscriptionDraftID || !tgState.WaitingForPlan {
		return "", false
	}
	switch plan {
	case "week", "month", "3months":
		return plan, true
	default:
		return "", false
	}
}

func finishTelegramSubscriptionDraft(token string, adminID int64, messageID int, data string) {
	plan, ok := subscriptionPlanForCallback(data)
	if !ok {
		showStaleAdminCallback(token, adminID, messageID)
		return
	}
	pass, err := createSubscription(tgState.TempLabel, plan, tgState.TempMaxDevs)
	if err != nil {
		sendTelegramPlain(token, adminID, "Не удалось создать подписку. Повторите выбор срока или нажмите /cancel.", nil)
		return
	}
	clearAnyTelegramWizard()

	dbMutex.Lock()
	entry := clonePasswordEntry(db.Passwords[pass])
	dbMutex.Unlock()
	if entry == nil {
		sendTelegramPlain(token, adminID, "Подписка уже отсутствует.", nil)
		return
	}
	link := fmt.Sprintf("wdtt://%s:%s:%s:%s", getPublicIP(), strings.ReplaceAll(entry.Ports, ",", ":"), pass, entry.VkHash)
	editTelegramPlain(token, adminID, messageID, "Подписка создана.\n\n"+link, telegramKeyboard(
		[]map[string]interface{}{telegramButton("Открыть подписку", telegramSensitiveCallback("viewpass_"+pass))},
		telegramNavRow("panel_subs"),
	))
}
