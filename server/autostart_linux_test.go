//go:build linux

package main

import (
	"errors"
	"os"
	"strings"
	"testing"
)

func TestLinuxAutostartIdempotenceAndFallback(t *testing.T) {
	_ = isolateEnv(t)
	enabled := false
	var calls []string
	ops := systemctlOps{
		checkAvailable: func() error { return nil },
		run: func(args ...string) (string, error) {
			calls = append(calls, strings.Join(args, " "))
			if len(args) >= 2 && args[1] == "enable" {
				enabled = true
			}
			if len(args) >= 2 && args[1] == "disable" {
				enabled = false
			}
			return "", nil
		},
		isActive:  func() bool { return false },
		isEnabled: func() (bool, error) { return enabled, nil },
	}

	unitPath, err := enableAutostartWithOps("/tmp/fcs", ops)
	if err != nil {
		t.Fatalf("enableAutostartWithOps (1st): %v", err)
	}
	if _, err := os.Stat(unitPath); err != nil {
		t.Fatalf("expected systemd unit file at %s: %v", unitPath, err)
	}
	// Second call must be idempotent.
	if _, err := enableAutostartWithOps("/tmp/fcs", ops); err != nil {
		t.Fatalf("enableAutostartWithOps (2nd): %v", err)
	}

	isEn, detail, err := autostartStatusWithOps(ops)
	if err != nil || !isEn || !strings.Contains(detail, "enabled") {
		t.Fatalf("unexpected autostart status: en=%v detail=%q err=%v", isEn, detail, err)
	}

	removed, err := disableAutostartWithOps(ops)
	if err != nil || !removed {
		t.Fatalf("disableAutostartWithOps (1st) = (%v, %v)", removed, err)
	}
	// Second disable must be idempotent.
	removed2, err := disableAutostartWithOps(ops)
	if err != nil || removed2 {
		t.Fatalf("disableAutostartWithOps (2nd) = (%v, %v)", removed2, err)
	}

	// Unavailable systemd must return a clear error.
	unavailableOps := systemctlOps{
		checkAvailable: func() error { return errors.New("dbus unavailable") },
	}
	if _, err := enableAutostartWithOps("/tmp/fcs", unavailableOps); err == nil || !strings.Contains(err.Error(), "fcs start") {
		t.Fatalf("expected clear manual fallback message when systemd unavailable, got: %v", err)
	}
}
