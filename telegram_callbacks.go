package main

import (
	"fmt"
	"log"
	"os/exec"
	"strings"
	"time"

	"golang.zx2c4.com/wireguard/device"
)

func handleCallback(
	token string,
	adminID int64,
	data string,
	messageID int,
	messageText string,
	wgDev *device.Device,
) bool {
	if data == "stale_callback" {
		showStaleAdminCallback(token, adminID, messageID)
		return true
	}
	if strings.HasPrefix(data, "r_") {
		resolved, ok := resolveTelegramCallback(data)
		if !ok {
			showStaleAdminCallback(token, adminID, messageID)
			return true
		}
		data = resolved
	}
	if handlePushCallback(token, adminID, data, messageID, messageText) {
		return true
	}
	if handleNotificationCallback(token, adminID, data, messageID, messageText) {
		return true
	}
	if handleNotificationPanelAction(token, adminID, data, messageID) {
		return true
	}
	if handleAdminBulkExtendCallback(token, adminID, data, messageID) {
		return true
	}
	if handleDeviceAdminCallback(token, adminID, data, messageID, wgDev) {
		return true
	}
	if strings.HasPrefix(data, "users_page_") {
		showUsersList(token, adminID, messageID, "all", telegramPage(strings.TrimPrefix(data, "users_page_")))
		return true
	}
	if strings.HasPrefix(data, "users_expiring_") {
		showUsersList(token, adminID, messageID, "expiring", telegramPage(strings.TrimPrefix(data, "users_expiring_")))
		return true
	}
	if strings.HasPrefix(data, "users_expired_") {
		showUsersList(token, adminID, messageID, "expired", telegramPage(strings.TrimPrefix(data, "users_expired_")))
		return true
	}
	if strings.HasPrefix(data, "users_blocked_") {
		showUsersList(token, adminID, messageID, "blocked", telegramPage(strings.TrimPrefix(data, "users_blocked_")))
		return true
	}
	if strings.HasPrefix(data, "devices_page_") {
		showDevicesPage(token, adminID, messageID, telegramPage(strings.TrimPrefix(data, "devices_page_")))
		return true
	}

	switch data {
	case "panel_main":
		clearAnyTelegramWizard()
		showMainPanel(
			token,
			adminID,
			messageID,
			true,
		)
		return true

	case "panel_subs":
		showSubscriptionsPanel(
			token,
			adminID,
			messageID,
			true,
		)
		return true
	case "panel_users":
		showUsersPanel(token, adminID, messageID)
		return true
	case "users_stats":
		showUsersStats(token, adminID, messageID)
		return true
	case "users_search":
		resetAdminUserCardState()
		tgState.WaitingUserSearch = true
		sendTelegramPlain(token, adminID, "🔎 Введите название, email, Telegram ID или идентификатор подписки:", map[string]interface{}{"inline_keyboard": [][]map[string]interface{}{telegramNavRow("panel_users")}})
		return true
	case "panel_push":
		editTelegramPlain(token, adminID, messageID, "📢 PUSH\n\nВыберите действие:", map[string]interface{}{"inline_keyboard": [][]map[string]interface{}{
			{{"text": "📢 Всем", "callback_data": "push_new"}, {"text": "👤 Пользователю", "callback_data": "push_user"}},
			{{"text": "📱 Push-устройства", "callback_data": "push_devices"}},
			telegramNavRow("panel_main"),
		}})
		return true
	case "panel_system":
		showSystemPanel(token, adminID, messageID, wgDev)
		return true
	case "panel_devices":
		showDevicesPage(token, adminID, messageID, 0)
		return true
	case "subs_list":
		sendPasswordList(
			token,
			adminID,
			messageID,
			true,
			wgDev,
		)
		return true
	case "subs_new":
		tgState.WaitingForLabel = true

		sendTelegram(
			token,
			adminID,
			"👤 Введите имя подписки:",
			nil,
		)

		return true

	case "plan_week":
		if !telegramSubscriptionWizardReadyForPlan() {
			showStaleAdminCallback(token, adminID, messageID)
			return true
		}
		tgState.WaitingForPlan = false
		tgState.TempPlan = "week"

		var keyboard [][]map[string]interface{}
		keyboard = append(keyboard, []map[string]interface{}{
			{"text": "Да", "callback_data": "ports_def"},
			{"text": "Нет", "callback_data": "ports_custom"},
		})

		sendTelegram(
			token,
			adminID,
			"⚙️ Использовать стандартные порты (56000, 56001, 9000)?",
			map[string]interface{}{"inline_keyboard": keyboard},
		)

		return true

	case "plan_month":
		if !telegramSubscriptionWizardReadyForPlan() {
			showStaleAdminCallback(token, adminID, messageID)
			return true
		}
		tgState.WaitingForPlan = false
		tgState.TempPlan = "month"

		var keyboard [][]map[string]interface{}
		keyboard = append(keyboard, []map[string]interface{}{
			{"text": "Да", "callback_data": "ports_def"},
			{"text": "Нет", "callback_data": "ports_custom"},
		})

		sendTelegram(
			token,
			adminID,
			"⚙️ Использовать стандартные порты (56000, 56001, 9000)?",
			map[string]interface{}{"inline_keyboard": keyboard},
		)

		return true

	case "plan_3months":
		if !telegramSubscriptionWizardReadyForPlan() {
			showStaleAdminCallback(token, adminID, messageID)
			return true
		}
		tgState.WaitingForPlan = false
		tgState.TempPlan = "3months"

		var keyboard [][]map[string]interface{}
		keyboard = append(keyboard, []map[string]interface{}{
			{"text": "Да", "callback_data": "ports_def"},
			{"text": "Нет", "callback_data": "ports_custom"},
		})

		sendTelegram(
			token,
			adminID,
			"⚙️ Использовать стандартные порты (56000, 56001, 9000)?",
			map[string]interface{}{"inline_keyboard": keyboard},
		)

		return true

	case "panel_devices_legacy_disabled":
		dbMutex.Lock()

		if len(db.Devices) == 0 {
			dbMutex.Unlock()

			editTelegram(
				token,
				adminID,
				messageID,
				"📱 Устройства отсутствуют.",
				map[string]interface{}{
					"inline_keyboard": [][]map[string]interface{}{
						{
							{
								"text":          "◀️ Назад",
								"callback_data": "panel_main",
							},
						},
					},
				},
			)

			return true
		}

		msg := "📱 *Список устройств*\n\n"

		for id, dev := range db.Devices {
			shortID := id
			if len(shortID) > 12 {
				shortID = shortID[:12]
			}

			owner := "Неизвестно"

			for pass, entry := range db.Passwords {
				if entry == nil {
					continue
				}

				if entry.DeviceID == id {
					if entry.Label != "" {
						owner = entry.Label
					} else {
						owner = pass
					}
					break
				}

				for _, devID := range entry.DeviceIDs {
					if devID == id {
						if entry.Label != "" {
							owner = entry.Label
						} else {
							owner = pass
						}
						break
					}
				}
			}

			msg += fmt.Sprintf(
				"🖥 `%s`\n"+
					"👤 `%s`\n"+
					"🌐 IP: `%s`\n"+
					"⬆️ %.2f МБ\n"+
					"⬇️ %.2f МБ\n\n",
				shortID,
				owner,
				dev.IP,
				float64(dev.UpBytes)/1024/1024,
				float64(dev.DownBytes)/1024/1024,
			)
		}

		keyboard := [][]map[string]interface{}{}

		for id := range db.Devices {
			owner := "Неизвестно"

			for pass, entry := range db.Passwords {
				if entry == nil {
					continue
				}

				if entry.DeviceID == id {
					if entry.Label != "" {
						owner = entry.Label
					} else {
						owner = pass
					}
					break
				}

				for _, devID := range entry.DeviceIDs {
					if devID == id {
						if entry.Label != "" {
							owner = entry.Label
						} else {
							owner = pass
						}
						break
					}
				}
			}

			keyboard = append(
				keyboard,
				[]map[string]interface{}{
					{
						"text":          fmt.Sprintf("❌ %s", owner),
						"callback_data": telegramSensitiveCallback("deldev_" + id),
					},
				},
			)
		}

		keyboard = append(
			keyboard,
			[]map[string]interface{}{
				{
					"text":          "◀️ Назад",
					"callback_data": "panel_main",
				},
			},
		)

		dbMutex.Unlock()

		editTelegram(
			token,
			adminID,
			messageID,
			msg,
			map[string]interface{}{
				"inline_keyboard": keyboard,
			},
		)

		return true

	case "panel_stats":
		dbMutex.Lock()

		totalSubs := len(db.Passwords)
		totalDevices := len(db.Devices)

		activeSubs := 0
		disabledSubs := 0

		var up int64
		var down int64

		for _, entry := range db.Passwords {
			if entry == nil {
				continue
			}

			if entry.IsDeactivated {
				disabledSubs++
			} else {
				activeSubs++
			}

			up += entry.UpBytes
			down += entry.DownBytes
		}

		dbMutex.Unlock()

		msg := fmt.Sprintf(
			"📊 *Статистика сервера*\n\n"+
				"👥 Подписок всего: *%d*\n"+
				"🟢 Активных: *%d*\n"+
				"🔴 Отключенных: *%d*\n\n"+
				"📱 Устройств: *%d*\n\n"+
				"⬆️ Отдано: *%.2f МБ*\n"+
				"⬇️ Получено: *%.2f МБ*",
			totalSubs,
			activeSubs,
			disabledSubs,
			totalDevices,
			float64(up)/1024/1024,
			float64(down)/1024/1024,
		)

		keyboard := [][]map[string]interface{}{
			{{
				"text":          "◀️ Назад",
				"callback_data": "panel_main",
			}},
		}

		editTelegram(
			token,
			adminID,
			messageID,
			msg,
			map[string]interface{}{
				"inline_keyboard": keyboard,
			},
		)

		return true

	case "panel_server":
		dbMutex.Lock()

		totalSubs := len(db.Passwords)
		totalDevices := len(db.Devices)

		activeSubs := 0
		disabledSubs := 0

		for _, entry := range db.Passwords {
			if entry == nil {
				continue
			}

			if entry.IsDeactivated {
				disabledSubs++
			} else {
				activeSubs++
			}
		}

		dbMutex.Unlock()

		msg := fmt.Sprintf(
			"⚙️ *Сервер*\n\n"+
				"🟢 Активных подписок: *%d*\n"+
				"🔴 Отключенных подписок: *%d*\n"+
				"📦 Всего подписок: *%d*\n"+
				"📱 Зарегистрировано устройств: *%d*",
			activeSubs,
			disabledSubs,
			totalSubs,
			totalDevices,
		)

		keyboard := [][]map[string]interface{}{
			{
				{
					"text":          "🔄 Перезапустить WDTT",
					"callback_data": telegramSensitiveCallback("server_restart"),
				},
			},
			{
				{
					"text":          "📊 Ресурсы VPS",
					"callback_data": "server_resources",
				},
			},
			{
				{
					"text":          "📜 Последние логи",
					"callback_data": "server_logs",
				},
			},
			{
				{
					"text":          "◀️ Назад",
					"callback_data": "panel_main",
				},
			},
		}

		editTelegram(
			token,
			adminID,
			messageID,
			msg,
			map[string]interface{}{
				"inline_keyboard": keyboard,
			},
		)

		return true

	case "server_restart":
		sendTelegram(
			token,
			adminID,
			"♻️ Перезапускаю WDTT...",
			nil,
		)

		go func() {
			time.Sleep(2 * time.Second)
			exec.Command(
				"systemctl",
				"restart",
				"wdtt",
			).Run()
		}()

		return true
	case "server_logs":
		out, err := exec.Command(
			"journalctl",
			"-u",
			"wdtt",
			"-n",
			"20",
			"--no-pager",
		).CombinedOutput()

		if err != nil {
			log.Printf("[BOT] journal read failed: %T", err)
			sendTelegramPlain(token, adminID, "❌ Не удалось получить логи. Попробуйте позже.", nil)
			return true
		}

		sendTelegramPlain(
			token,
			adminID,
			"📜 Последние логи:\n\n"+sanitizeTelegramLogOutput(string(out), token),
			nil,
		)

		return true
	case "server_resources":
		uptime, _ := exec.Command(
			"bash",
			"-c",
			"uptime -p",
		).Output()

		load, _ := exec.Command(
			"bash",
			"-c",
			"uptime | awk -F'load average:' '{print $2}'",
		).Output()

		cpu, _ := exec.Command(
			"bash",
			"-c",
			"nproc",
		).Output()

		ram, _ := exec.Command(
			"bash",
			"-c",
			"free -m | awk '/Mem:/ {print $3\" MB / \"$2\" MB\"}'",
		).Output()

		disk, _ := exec.Command(
			"bash",
			"-c",
			"df -h / | awk 'NR==2 {print $3\" / \"$2\" (\"$5\")\"}'",
		).Output()

		msg := fmt.Sprintf(
			"📊 *Ресурсы VPS*\n\n"+
				"⏱ Uptime: `%s`\n"+
				"🖥 CPU ядер: `%s`\n"+
				"📈 Load Average:%s\n"+
				"💾 RAM: `%s`\n"+
				"💽 Диск: `%s`",
			strings.TrimSpace(string(uptime)),
			strings.TrimSpace(string(cpu)),
			strings.TrimSpace(string(load)),
			strings.TrimSpace(string(ram)),
			strings.TrimSpace(string(disk)),
		)

		sendTelegram(
			token,
			adminID,
			msg,
			nil,
		)

		return true
	}

	return false
}

func telegramSubscriptionWizardReadyForPlan() bool {
	return tgState.WaitingForPlan && strings.TrimSpace(tgState.TempLabel) != "" && tgState.TempMaxDevs > 0
}

func telegramSubscriptionWizardReadyForPorts() bool {
	if strings.TrimSpace(tgState.TempLabel) == "" || tgState.TempMaxDevs <= 0 {
		return false
	}
	switch tgState.TempPlan {
	case "week", "month", "3months":
		return !tgState.WaitingForPlan && !tgState.WaitingForPorts
	default:
		return false
	}
}

func showStaleAdminCallback(token string, adminID int64, messageID int) {
	editTelegramPlain(token, adminID, messageID, "⚠️ Эта кнопка устарела. Откройте раздел заново.", map[string]interface{}{"inline_keyboard": [][]map[string]interface{}{telegramNavRow("panel_main")}})
}

func sanitizeTelegramLogOutput(value, botToken string) string {
	for _, marker := range []string{"bot-token=", "bot_token=", "telegram_auth_token=", "jwt_secret=", "yookassa-secret-key="} {
		searchFrom := 0
		for searchFrom < len(value) {
			relative := strings.Index(strings.ToLower(value[searchFrom:]), marker)
			if relative < 0 {
				break
			}
			start := searchFrom + relative
			if start < 0 {
				break
			}
			end := start + len(marker)
			for end < len(value) && value[end] != ' ' && value[end] != '\n' && value[end] != '\r' && value[end] != '\t' {
				end++
			}
			value = value[:start] + marker + "[redacted]" + value[end:]
			searchFrom = start + len(marker) + len("[redacted]")
		}
	}
	if botToken != "" {
		value = strings.ReplaceAll(value, botToken, "[redacted]")
	}
	const limit = 3500
	if runes := []rune(value); len(runes) > limit {
		value = string(runes[len(runes)-limit:])
	}
	return value
}

func showSystemPanel(token string, adminID int64, messageID int, wgDev *device.Device) {
	dbMutex.Lock()
	databaseOK := db != nil && db.Passwords != nil && db.Devices != nil && db.Users != nil
	dbMutex.Unlock()
	pushOK := fcmConfigurationStatus()
	apiState, databaseState, pushState := "🟢", "🟢", "🔴"
	if !databaseOK {
		databaseState = "🔴"
		apiState = "🔴"
	}
	if pushOK {
		pushState = "🟢"
	}
	vpnState := "🔴"
	if wgDev != nil {
		vpnState = "🟢"
	}
	text := fmt.Sprintf("🛠 *Система*\n\n%s API\n%s Database\n🟢 Telegram\n%s Push\n%s VPN\n\nСтатусы показывают только доступные локальные проверки; секреты конфигурации не выводятся.", apiState, databaseState, pushState, vpnState)
	editTelegram(token, adminID, messageID, text, map[string]interface{}{"inline_keyboard": [][]map[string]interface{}{
		{{"text": "🔄 Обновить", "callback_data": "panel_system"}},
		telegramNavRow("panel_main"),
	}})
}
