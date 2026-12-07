package server

func showMainPanel(token string, adminID int64, messageID int, edit bool) {
	showTelegramPanel(token, adminID, messageID, edit, "Hoplet · Администрирование",
		[]map[string]interface{}{telegramButton("Подписки", "panel_subs"), telegramButton("Устройства", "panel_devices")},
		[]map[string]interface{}{telegramButton("Уведомления", "panel_alerts"), telegramButton("Сервер", "panel_server")},
	)
}

func showSubscriptionsPanel(token string, adminID int64, messageID int, edit bool) {
	showTelegramPanel(token, adminID, messageID, edit, "Подписки",
		[]map[string]interface{}{telegramButton("Создать", "subs_new"), telegramButton("Поиск", "users_search")},
		[]map[string]interface{}{telegramButton("Все подписки", "subs_list"), telegramButton("Фильтры", "panel_users")},
		[]map[string]interface{}{telegramButton("Массовое продление", adminBulkExtendStartCallback)},
		telegramNavRow("panel_main"),
	)
}

func showTelegramAlertsPanel(token string, adminID int64, messageID int) {
	showTelegramPanel(token, adminID, messageID, true, "Уведомления",
		[]map[string]interface{}{telegramButton("Новое уведомление", "nt_new"), telegramButton("История", notificationPanelCallback)},
		[]map[string]interface{}{telegramButton("Push в Android", "panel_push")},
		telegramNavRow("panel_main"),
	)
}

func showTelegramPanel(token string, adminID int64, messageID int, edit bool, title string, rows ...[]map[string]interface{}) {
	markup := telegramKeyboard(rows...)
	if edit {
		editTelegramPlain(token, adminID, messageID, title, markup)
		return
	}
	sendTelegramPlain(token, adminID, title, markup)
}
