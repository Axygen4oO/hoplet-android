package main

import "golang.zx2c4.com/wireguard/device"

func handleCommand(
	token string,
	adminID int64,
	cmd string,
	wgDev *device.Device,
) bool {
	cmd = commandName(cmd)

	switch cmd {
	case "/push":
		startPushWizard(token, adminID)
		return true
	case "/pushuser":
		startPushUserWizard(token, adminID)
		return true
	case "/notify":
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
		sendPasswordList(
			token,
			adminID,
			0,
			false,
			wgDev,
		)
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
		tgState.WaitingForDevices || tgState.WaitingForPorts || tgState.WaitingForLabel || tgState.WaitingForPlan ||
		tgState.WaitingExtendDays || tgState.WaitingSetDays || tgState.WaitingUserExtendDays ||
		tgState.WaitingUserMessage || tgState.WaitingUserDeviceLimit || tgState.PendingUserDeviceLimit || tgState.WaitingBulkExtendDays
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
	tgState.WaitingForPorts = false
	tgState.WaitingForLabel = false
	tgState.WaitingForPlan = false
	tgState.WaitingExtendDays = false
	tgState.WaitingSetDays = false
	tgState.WaitingUserSearch = false
	tgState.TargetPassword = ""
	tgState.TempMaxDevs = 0
	tgState.TempPorts = ""
	tgState.TempLabel = ""
	tgState.TempPlan = ""
}
