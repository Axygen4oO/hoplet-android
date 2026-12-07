package server

import (
	"errors"
	"fmt"
	"strconv"
	"strings"
)

var errAdminDeviceLimitChanged = errors.New("subscription device limit changed")

func adminDeviceLimitButton(subscriptionID string) map[string]interface{} {
	return telegramButton("📱 Изменить лимит устройств", telegramSensitiveCallback("user_limit_start_"+subscriptionID))
}

func handleAdminDeviceLimitCallback(token string, adminID int64, data string, messageID int) bool {
	switch {
	case strings.HasPrefix(data, "user_limit_start_"):
		subscriptionID := strings.TrimPrefix(data, "user_limit_start_")
		snapshot, err := loadAdminUserCardSnapshot(subscriptionID)
		if err != nil {
			renderAdminUserCardError(token, adminID, messageID, true, subscriptionID, "подписка не найдена")
			return true
		}

		resetAdminUserCardState()
		tgState.TargetUserSubscriptionID = subscriptionID
		tgState.WizardDeviceLimitCurrent = adminUserDeviceLimit(snapshot.User, snapshot.Entry)
		tgState.WaitingUserDeviceLimit = true

		sendTelegram(
			token,
			adminID,
			fmt.Sprintf(
				"📱 *Изменение лимита устройств*\n\nТекущее значение: %d\n\nВведите новое количество устройств:",
				tgState.WizardDeviceLimitCurrent,
			),
			nil,
		)
		return true

	case data == "user_limit_confirm":
		if !tgState.PendingUserDeviceLimit || tgState.TargetUserSubscriptionID == "" {
			showStaleAdminCallback(token, adminID, messageID)
			return true
		}

		subscriptionID := tgState.TargetUserSubscriptionID
		oldLimit := tgState.WizardDeviceLimitCurrent
		newLimit := tgState.WizardDevices
		resetAdminUserCardState()

		actualOldLimit, err := adminChangeSubscriptionDeviceLimitByID(subscriptionID, oldLimit, newLimit)
		if err != nil {
			message := adminDeviceLimitErrorMessage(err)
			editTelegram(
				token,
				adminID,
				messageID,
				"❌ "+adminTelegramMarkdownEscape(message),
				telegramKeyboard(
					[]map[string]interface{}{telegramButton("👤 Вернуться в карточку", telegramSensitiveCallback("usercard_"+subscriptionID))},
				),
			)
			return true
		}

		sendTelegram(
			token,
			adminID,
			fmt.Sprintf("✅ Лимит устройств изменён\n\nБыло: %d\nСтало: %d", actualOldLimit, newLimit),
			nil,
		)
		renderAdminUserCard(token, adminID, messageID, true, subscriptionID)
		return true

	case strings.HasPrefix(data, "user_limit_cancel_"):
		subscriptionID := strings.TrimPrefix(data, "user_limit_cancel_")
		if tgState.TargetUserSubscriptionID != subscriptionID || (!tgState.WaitingUserDeviceLimit && !tgState.PendingUserDeviceLimit) {
			showStaleAdminCallback(token, adminID, messageID)
			return true
		}
		resetAdminUserCardState()
		renderAdminUserCard(token, adminID, messageID, true, subscriptionID)
		return true
	}

	return false
}

func handleAdminDeviceLimitInput(token string, adminID int64, input string) bool {
	if !tgState.WaitingUserDeviceLimit {
		return false
	}

	limit, err := strconv.Atoi(strings.TrimSpace(input))
	if err != nil || validateSubscriptionDeviceLimit(limit) != nil {
		sendTelegram(
			token,
			adminID,
			"❌ Некорректное количество устройств.\n\nВведите целое число в допустимом диапазоне.",
			nil,
		)
		return true
	}

	snapshot, err := loadAdminUserCardSnapshot(tgState.TargetUserSubscriptionID)
	if err != nil {
		resetAdminUserCardState()
		sendTelegram(token, adminID, "❌ Не удалось изменить лимит устройств: подписка не найдена.", nil)
		return true
	}

	currentLimit := adminUserDeviceLimit(snapshot.User, snapshot.Entry)
	tgState.WaitingUserDeviceLimit = false
	tgState.PendingUserDeviceLimit = true
	tgState.WizardDeviceLimitCurrent = currentLimit
	tgState.WizardDevices = limit

	text := fmt.Sprintf(
		"⚠️ *Изменение лимита устройств*\n\nПодписка: %s\nТекущий лимит: %d\nНовый лимит: %d",
		adminTelegramMarkdownEscape(passwordEntryLabel(snapshot.Entry, snapshot.SubscriptionID, 0)),
		currentLimit,
		limit,
	)
	sendTelegram(
		token,
		adminID,
		text,
		telegramKeyboard(
			[]map[string]interface{}{
				telegramButton("✅ Подтвердить", telegramSensitiveCallback("user_limit_confirm")),
				telegramButton("❌ Отмена", telegramSensitiveCallback("user_limit_cancel_"+snapshot.SubscriptionID)),
			},
		),
	)
	return true
}

func adminChangeSubscriptionDeviceLimitByID(subscriptionID string, expectedOldLimit, newLimit int) (int, error) {
	if err := validateSubscriptionDeviceLimit(newLimit); err != nil {
		return 0, err
	}

	dbMutex.Lock()
	defer dbMutex.Unlock()

	entry := db.Passwords[subscriptionID]
	if entry == nil {
		return 0, errors.New("subscription not found")
	}

	user, _ := findUserBySubscriptionID(subscriptionID)
	currentLimit := adminUserDeviceLimit(user, entry)
	if currentLimit != expectedOldLimit {
		return currentLimit, errAdminDeviceLimitChanged
	}
	if err := changeSubscriptionDeviceLimit(subscriptionID, newLimit); err != nil {
		return currentLimit, err
	}
	return currentLimit, nil
}

func adminDeviceLimitErrorMessage(err error) string {
	switch {
	case errors.Is(err, errAdminDeviceLimitChanged):
		return "Лимит подписки уже изменился. Откройте карточку и повторите действие."
	case err != nil && strings.Contains(err.Error(), "device limit must be between"):
		return "Некорректное количество устройств."
	case err != nil && (strings.Contains(err.Error(), "not found") || strings.Contains(err.Error(), "not linked")):
		return "Не удалось изменить лимит устройств: подписка не найдена."
	default:
		return "Не удалось изменить лимит устройств. Повторите попытку позже."
	}
}
