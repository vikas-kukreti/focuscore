//go:build windows

package main

import (
	"errors"
	"fmt"
	"strings"

	"golang.org/x/sys/windows/registry"
)

const (
	windowsRunKey   = `Software\Microsoft\Windows\CurrentVersion\Run`
	windowsRunValue = "FocusCoreServer"
)

func enableAutostart(exePath string, _ Paths) (string, error) {
	k, _, err := registry.CreateKey(registry.CURRENT_USER, windowsRunKey, registry.SET_VALUE)
	if err != nil {
		return "", fmt.Errorf("open HKCU Run registry key: %w", err)
	}
	defer k.Close()

	cmd := fmt.Sprintf(`"%s" start`, exePath)
	if err := k.SetStringValue(windowsRunValue, cmd); err != nil {
		return "", fmt.Errorf("set HKCU Run value %s: %w", windowsRunValue, err)
	}
	return `HKCU\` + windowsRunKey + `\` + windowsRunValue, nil
}

func disableAutostart(_ Paths) (bool, error) {
	k, err := registry.OpenKey(registry.CURRENT_USER, windowsRunKey, registry.QUERY_VALUE|registry.SET_VALUE)
	if err != nil {
		if errors.Is(err, registry.ErrNotExist) {
			return false, nil
		}
		return false, fmt.Errorf("open HKCU Run registry key: %w", err)
	}
	defer k.Close()

	if _, _, err := k.GetStringValue(windowsRunValue); err != nil {
		if errors.Is(err, registry.ErrNotExist) {
			return false, nil
		}
		return false, err
	}
	if err := k.DeleteValue(windowsRunValue); err != nil && !errors.Is(err, registry.ErrNotExist) {
		return false, fmt.Errorf("delete HKCU Run value %s: %w", windowsRunValue, err)
	}
	return true, nil
}

func autostartStatus(_ Paths) (bool, string, error) {
	k, err := registry.OpenKey(registry.CURRENT_USER, windowsRunKey, registry.QUERY_VALUE)
	if err != nil {
		if errors.Is(err, registry.ErrNotExist) {
			return false, "disabled", nil
		}
		return false, "", fmt.Errorf("open HKCU Run registry key: %w", err)
	}
	defer k.Close()

	val, _, err := k.GetStringValue(windowsRunValue)
	if err != nil {
		if errors.Is(err, registry.ErrNotExist) {
			return false, "disabled", nil
		}
		return false, "", err
	}
	if strings.TrimSpace(val) == "" {
		return false, "disabled", nil
	}
	return true, fmt.Sprintf("enabled (HKCU Run: %s)", val), nil
}

func cleanupAutostartOnUninstall(paths Paths) {
	_, _ = disableAutostart(paths)
}
