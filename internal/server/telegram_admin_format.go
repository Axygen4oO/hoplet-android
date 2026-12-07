package server

import "strings"

func telegramPlanCode(plan string) string {
	switch strings.ToLower(strings.TrimSpace(plan)) {
	case "week", "неделя":
		return "week"
	case "month", "месяц":
		return "month"
	case "3months", "3 месяца":
		return "3months"
	default:
		return ""
	}
}

func telegramPlanLabel(plan string) string {
	switch telegramPlanCode(plan) {
	case "week":
		return "Неделя"
	case "month":
		return "1 месяц"
	case "3months":
		return "3 месяца"
	default:
		if strings.TrimSpace(plan) == "" {
			return "Не указан"
		}
		return plan
	}
}

func telegramBoundDeviceCount(entry *PasswordEntry) int {
	if entry == nil {
		return 0
	}
	if len(entry.DeviceIDs) > 0 {
		return len(entry.DeviceIDs)
	}
	if entry.DeviceID != "" && entry.DeviceID != "multi" {
		return 1
	}
	return 0
}

func telegramDeviceIDs(entry *PasswordEntry) []string {
	if entry == nil {
		return nil
	}
	if len(entry.DeviceIDs) > 0 {
		result := make([]string, 0, len(entry.DeviceIDs))
		for _, id := range entry.DeviceIDs {
			if strings.TrimSpace(id) == "" {
				continue
			}
			result = append(result, id)
		}
		return result
	}
	if entry.DeviceID != "" && entry.DeviceID != "multi" {
		return []string{entry.DeviceID}
	}
	return nil
}
