package server

import "golang.zx2c4.com/wireguard/device"

func handleCommand(
	token string,
	adminID int64,
	cmd string,
	_ *device.Device,
) bool {
	cmd = commandName(cmd)

	switch cmd {
	case "/push":
		clearAnyTelegramWizard()
		startPushWizard(token, adminID)
		return true
	case "/pushuser":
		clearAnyTelegramWizard()
		startPushUserWizard(token, adminID)
		return true
	case "/notify":
		clearAnyTelegramWizard()
		startNotificationWizard(token, adminID)
		return true

	case "/cancel":
		if cancelAnyTelegramWizard() {
			sendTelegramPlain(token, adminID, "✅ Текущее действие отменено.", nil)
		} else {
			sendTelegramPlain(token, adminID, "Активных действий нет.", nil)
		}
		return true

	case "/start", "/help":
		clearAnyTelegramWizard()
		showMainPanel(
			token,
			adminID,
			0,
			false,
		)
		return true

	case "/panel":
		clearAnyTelegramWizard()
		showMainPanel(token, adminID, 0, false)
		return true

	case "/list":
		clearAnyTelegramWizard()
		showUsersList(token, adminID, 0, "all", 0)
		return true

	}

	return false
}

func commandName(cmd string) string {
	for i, char := range cmd {
		if char == ' ' || char == '\n' || char == '\t' {
			return cmd[:i]
		}
	}
	return cmd
}

func cancelAnyTelegramWizard() bool {
	active := hasActiveNotificationCompose() || hasActivePushCompose() ||
		tgState.WaitingForDevices || tgState.WaitingForLabel || tgState.WaitingForPlan ||
		tgState.WaitingExtendDays || tgState.WaitingSetDays || tgState.WaitingUserExtendDays ||
		tgState.WaitingUserDeviceLimit || tgState.PendingUserDeviceLimit || tgState.WaitingBulkExtendDays
	active = active || tgState.WaitingUserSearch
	if !active {
		return false
	}
	clearAnyTelegramWizard()
	return true
}

func clearAnyTelegramWizard() {
	resetPushComposeState()
	resetNotificationComposeState()
	resetAdminBulkExtendState()
	resetAdminUserCardState()
	tgState.WaitingForDevices = false
	tgState.WaitingForLabel = false
	tgState.WaitingForPlan = false
	tgState.WaitingExtendDays = false
	tgState.WaitingSetDays = false
	tgState.WaitingUserSearch = false
	tgState.TargetPassword = ""
	tgState.TempMaxDevs = 0
	tgState.TempLabel = ""
	tgState.SubscriptionDraftID = ""
}
