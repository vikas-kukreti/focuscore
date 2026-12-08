//go:build linux

package main

import (
	"context"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"time"
)

type systemctlOps struct {
	checkAvailable func() error
	run            func(args ...string) (string, error)
	isActive       func() bool
	isEnabled      func() (bool, error)
}

func defaultSystemctlOps() systemctlOps {
	run := func(args ...string) (string, error) {
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		out, err := exec.CommandContext(ctx, "systemctl", args...).CombinedOutput()
		return strings.TrimSpace(string(out)), err
	}
	return systemctlOps{
		checkAvailable: func() error {
			if _, err := exec.LookPath("systemctl"); err != nil {
				return fmt.Errorf("systemctl not found: %w", err)
			}
			if _, err := os.Stat("/run/systemd/system"); err != nil {
				return errors.New("systemd is not running as PID 1")
			}
			out, err := run("--user", "show-environment")
			if err != nil {
				if out != "" {
					return fmt.Errorf("systemd user session is unavailable (%s)", out)
				}
				return fmt.Errorf("systemd user session is unavailable: %w", err)
			}
			return nil
		},
		run: run,
		isActive: func() bool {
			_, err := run("--user", "is-active", "--quiet", systemdServiceName)
			return err == nil
		},
		isEnabled: func() (bool, error) {
			out, err := run("--user", "is-enabled", systemdServiceName)
			if err != nil {
				return false, err
			}
			return strings.TrimSpace(out) == "enabled", nil
		},
	}
}

func systemdUnitPath() (string, error) {
	home, err := os.UserHomeDir()
	if err != nil {
		return "", fmt.Errorf("resolve home directory: %w", err)
	}
	cfgRoot := xdgDir("XDG_CONFIG_HOME", filepath.Join(home, ".config"))
	return filepath.Join(cfgRoot, "systemd", "user", systemdServiceName), nil
}

func enableAutostart(exePath string, _ Paths) (string, error) {
	return enableAutostartWithOps(exePath, defaultSystemctlOps())
}

func enableAutostartWithOps(exePath string, ops systemctlOps) (string, error) {
	if err := ops.checkAvailable(); err != nil {
		return "", fmt.Errorf("%w\nManual server control ('fcs start' / 'fcs stop') still works. On WSL, enable systemd in /etc/wsl.conf to use autostart", err)
	}
	unitPath, err := systemdUnitPath()
	if err != nil {
		return "", err
	}
	if err := os.MkdirAll(filepath.Dir(unitPath), 0o755); err != nil {
		return "", fmt.Errorf("create systemd user dir: %w", err)
	}
	unitContent := renderSystemdUnit(exePath)
	if err := writeFileAtomic(unitPath, []byte(unitContent), 0o644); err != nil {
		return "", fmt.Errorf("write systemd unit %s: %w", unitPath, err)
	}
	if out, err := ops.run("--user", "daemon-reload"); err != nil {
		return "", fmt.Errorf("systemctl --user daemon-reload failed (%s): %w", out, err)
	}
	if out, err := ops.run("--user", "enable", systemdServiceName); err != nil {
		return "", fmt.Errorf("systemctl --user enable %s failed (%s): %w", systemdServiceName, out, err)
	}
	return unitPath, nil
}

func disableAutostart(_ Paths) (bool, error) {
	return disableAutostartWithOps(defaultSystemctlOps())
}

func disableAutostartWithOps(ops systemctlOps) (bool, error) {
	unitPath, err := systemdUnitPath()
	if err != nil {
		return false, err
	}
	_, statErr := os.Stat(unitPath)
	fileExists := statErr == nil

	wasEnabled := false
	if ops.checkAvailable() == nil {
		if en, err := ops.isEnabled(); err == nil && en {
			wasEnabled = true
		}
		_, _ = ops.run("--user", "disable", systemdServiceName)
	}

	if fileExists {
		if err := os.Remove(unitPath); err != nil && !errors.Is(err, os.ErrNotExist) {
			return false, fmt.Errorf("remove systemd unit %s: %w", unitPath, err)
		}
	}

	if ops.checkAvailable() == nil && (fileExists || wasEnabled) {
		_, _ = ops.run("--user", "daemon-reload")
	}

	return fileExists || wasEnabled, nil
}

func autostartStatus(_ Paths) (bool, string, error) {
	return autostartStatusWithOps(defaultSystemctlOps())
}

func autostartStatusWithOps(ops systemctlOps) (bool, string, error) {
	unitPath, err := systemdUnitPath()
	if err != nil {
		return false, "", err
	}
	_, statErr := os.Stat(unitPath)
	fileExists := statErr == nil

	if err := ops.checkAvailable(); err != nil {
		if fileExists {
			return false, fmt.Sprintf("disabled (unit file exists at %s, systemd user session unavailable)", unitPath), nil
		}
		return false, "disabled (systemd user session unavailable)", nil
	}
	if en, err := ops.isEnabled(); err == nil && en {
		return true, fmt.Sprintf("enabled (systemd user unit: %s)", unitPath), nil
	}
	if fileExists {
		return false, fmt.Sprintf("disabled (unit file exists at %s, not enabled)", unitPath), nil
	}
	return false, "disabled", nil
}

func cleanupAutostartOnUninstall(paths Paths) {
	_, _ = disableAutostart(paths)
}

func maybeStopServiceManager(pid int) (bool, error) {
	ops := defaultSystemctlOps()
	if ops.checkAvailable() != nil {
		return false, nil
	}
	if !ops.isActive() {
		return false, nil
	}
	out, err := ops.run("--user", "stop", systemdServiceName)
	if err != nil {
		return true, fmt.Errorf("systemctl --user stop %s failed (%s): %w", systemdServiceName, out, err)
	}
	deadline := time.Now().Add(5 * time.Second)
	for time.Now().Before(deadline) {
		if !isFCSProcessRunning(pid) {
			return true, nil
		}
		time.Sleep(50 * time.Millisecond)
	}
	return true, nil
}
