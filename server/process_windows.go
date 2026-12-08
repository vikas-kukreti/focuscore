//go:build windows

package main

import (
	"context"
	"fmt"
	"os"
	"os/signal"
	"path/filepath"
	"strings"
	"syscall"
	"time"

	"golang.org/x/sys/windows"
)

func detachedSysProcAttr() *syscall.SysProcAttr {
	return &syscall.SysProcAttr{
		CreationFlags: windows.DETACHED_PROCESS | windows.CREATE_NEW_PROCESS_GROUP,
		HideWindow:    true,
	}
}

func maybeStopServiceManager(_ int) (bool, error) {
	return false, nil
}

func stopEventName(pid int) string {
	return fmt.Sprintf("Local\\FocusCoreServerStop-%d", pid)
}

func queryProcessImageBase(h windows.Handle) (string, error) {
	buf := make([]uint16, 1024)
	size := uint32(len(buf))
	if err := windows.QueryFullProcessImageName(h, 0, &buf[0], &size); err != nil {
		return "", err
	}
	full := windows.UTF16ToString(buf[:size])
	return strings.ToLower(filepath.Base(full)), nil
}

func matchesWindowsFCS(base string) bool {
	if base == "fcs.exe" {
		return true
	}
	if selfExe, err := os.Executable(); err == nil {
		if strings.EqualFold(base, filepath.Base(selfExe)) {
			return true
		}
	}
	return false
}

func isFCSProcessRunning(pid int) bool {
	if pid <= 0 {
		return false
	}
	h, err := windows.OpenProcess(windows.PROCESS_QUERY_LIMITED_INFORMATION|windows.SYNCHRONIZE, false, uint32(pid))
	if err != nil {
		return false
	}
	defer windows.CloseHandle(h)

	wait, err := windows.WaitForSingleObject(h, 0)
	if err != nil || wait != uint32(windows.WAIT_TIMEOUT) {
		return false
	}
	base, err := queryProcessImageBase(h)
	if err != nil {
		return false
	}
	return matchesWindowsFCS(base)
}

func terminateTrackedProcess(pid int) error {
	if !isFCSProcessRunning(pid) {
		return nil
	}
	h, err := windows.OpenProcess(
		windows.PROCESS_QUERY_LIMITED_INFORMATION|windows.PROCESS_TERMINATE|windows.SYNCHRONIZE,
		false,
		uint32(pid),
	)
	if err != nil {
		return nil
	}
	defer windows.CloseHandle(h)

	base, err := queryProcessImageBase(h)
	if err != nil || !matchesWindowsFCS(base) {
		return fmt.Errorf("pid %d does not belong to fcs", pid)
	}

	// Signal graceful shutdown event first so SQLite checkpoints cleanly.
	if namePtr, err := windows.UTF16PtrFromString(stopEventName(pid)); err == nil {
		if ev, err := windows.OpenEvent(windows.EVENT_MODIFY_STATE, false, namePtr); err == nil {
			_ = windows.SetEvent(ev)
			_ = windows.CloseHandle(ev)
			if wait, _ := windows.WaitForSingleObject(h, 3000); wait == windows.WAIT_OBJECT_0 {
				return nil
			}
		}
	}

	if err := windows.TerminateProcess(h, 0); err != nil {
		wait, _ := windows.WaitForSingleObject(h, 500)
		if wait == windows.WAIT_OBJECT_0 {
			return nil
		}
		return fmt.Errorf("terminate pid %d: %w", pid, err)
	}
	wait, err := windows.WaitForSingleObject(h, 2000)
	if err != nil || wait != windows.WAIT_OBJECT_0 {
		return fmt.Errorf("pid %d did not terminate within timeout", pid)
	}
	return nil
}

func watchShutdownSignals(ctx context.Context, cancel context.CancelFunc) {
	ch := make(chan os.Signal, 2)
	signal.Notify(ch, os.Interrupt, syscall.SIGTERM)

	namePtr, err := windows.UTF16PtrFromString(stopEventName(os.Getpid()))
	var ev windows.Handle
	if err == nil {
		ev, _ = windows.CreateEvent(nil, 1, 0, namePtr)
	}

	go func() {
		defer signal.Stop(ch)
		select {
		case <-ch:
			cancel()
		case <-ctx.Done():
		}
		if ev != 0 {
			_ = windows.SetEvent(ev)
		}
	}()

	if ev != 0 {
		go func() {
			defer windows.CloseHandle(ev)
			_, _ = windows.WaitForSingleObject(ev, windows.INFINITE)
			cancel()
		}()
	}
}

func cleanupLeftoverUpdateArtifacts() {
	exePath, err := os.Executable()
	if err != nil {
		return
	}
	for _, suffix := range []string{".old", ".del"} {
		candidate := exePath + suffix
		if _, err := os.Stat(candidate); err == nil {
			_ = os.Remove(candidate)
		}
	}
	// Clean backup files older than a short moment if invoked via cmd.
	time.Sleep(0)
}
