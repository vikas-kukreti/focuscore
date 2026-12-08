//go:build darwin

package main

import (
	"context"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"time"
)

func launchdPlistPath() (string, error) {
	home, err := os.UserHomeDir()
	if err != nil {
		return "", fmt.Errorf("resolve home directory: %w", err)
	}
	return filepath.Join(home, "Library", "LaunchAgents", launchdLabel+".plist"), nil
}

func runLaunchctl(args ...string) {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	_ = exec.CommandContext(ctx, "/bin/launchctl", args...).Run()
}

func guiTarget() string {
	return fmt.Sprintf("gui/%d", os.Getuid())
}

func enableAutostart(exePath string, paths Paths) (string, error) {
	if err := ensurePrivateDir(paths.LogDir); err != nil {
		return "", fmt.Errorf("create log directory %s: %w", paths.LogDir, err)
	}
	plistPath, err := launchdPlistPath()
	if err != nil {
		return "", err
	}
	if err := os.MkdirAll(filepath.Dir(plistPath), 0o755); err != nil {
		return "", fmt.Errorf("create LaunchAgents directory: %w", err)
	}
	content, err := renderLaunchdPlist(exePath, paths.LogFile)
	if err != nil {
		return "", fmt.Errorf("render launchd plist: %w", err)
	}
	if err := writeFileAtomic(plistPath, []byte(content), 0o644); err != nil {
		return "", fmt.Errorf("write LaunchAgent %s: %w", plistPath, err)
	}
	runLaunchctl("enable", guiTarget()+"/"+launchdLabel)
	return plistPath, nil
}

func disableAutostart(_ Paths) (bool, error) {
	plistPath, err := launchdPlistPath()
	if err != nil {
		return false, err
	}
	_, statErr := os.Stat(plistPath)
	exists := statErr == nil

	runLaunchctl("disable", guiTarget()+"/"+launchdLabel)
	if exists {
		if err := os.Remove(plistPath); err != nil && !errors.Is(err, os.ErrNotExist) {
			return false, fmt.Errorf("remove LaunchAgent %s: %w", plistPath, err)
		}
	}
	return exists, nil
}

func autostartStatus(_ Paths) (bool, string, error) {
	plistPath, err := launchdPlistPath()
	if err != nil {
		return false, "", err
	}
	if _, err := os.Stat(plistPath); err == nil {
		return true, fmt.Sprintf("enabled (LaunchAgent: %s)", plistPath), nil
	} else if !errors.Is(err, os.ErrNotExist) {
		return false, "", err
	}
	return false, "disabled", nil
}

func cleanupAutostartOnUninstall(paths Paths) {
	runLaunchctl("bootout", guiTarget()+"/"+launchdLabel)
	_, _ = disableAutostart(paths)
}

func maybeStopServiceManager(_ int) (bool, error) {
	return false, nil
}
