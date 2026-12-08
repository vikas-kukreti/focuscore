//go:build !windows

package main

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"os/signal"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"syscall"
	"time"
)

func detachedSysProcAttr() *syscall.SysProcAttr {
	return &syscall.SysProcAttr{
		Setsid: true,
	}
}

func cleanupLeftoverUpdateArtifacts() {}

func matchesFCSExecutable(arg0, exeTarget, selfExe string) bool {
	selfBase := filepath.Base(selfExe)
	for _, candidate := range []string{arg0, exeTarget} {
		if candidate == "" {
			continue
		}
		base := filepath.Base(strings.TrimSuffix(candidate, " (deleted)"))
		if base == "fcs" || (selfBase != "" && base == selfBase) {
			return true
		}
	}
	return false
}

func isFCSProcessRunning(pid int) bool {
	if pid <= 0 {
		return false
	}
	if err := syscall.Kill(pid, 0); err != nil {
		return false
	}

	selfExe, _ := os.Executable()

	if runtime.GOOS == "linux" {
		statBytes, err := os.ReadFile(fmt.Sprintf("/proc/%d/stat", pid))
		if err != nil {
			// /proc might not be mounted in minimal environments; if /proc exists
			// and returned ENOENT/EACCES, process is dead or inaccessible.
			if _, statErr := os.Stat("/proc/self"); statErr == nil {
				return false
			}
			return true
		}
		if idx := bytes.LastIndexByte(statBytes, ')'); idx >= 0 && idx+2 < len(statBytes) {
			state := statBytes[idx+2]
			if state == 'Z' || state == 'X' {
				return false
			}
		}

		cmdlineBytes, err := os.ReadFile(fmt.Sprintf("/proc/%d/cmdline", pid))
		if err != nil {
			return false
		}
		rawArgs := bytes.Split(cmdlineBytes, []byte{0})
		var args []string
		for _, a := range rawArgs {
			if len(a) > 0 {
				args = append(args, string(a))
			}
		}
		if len(args) == 0 {
			return false
		}
		exeTarget, _ := os.Readlink(fmt.Sprintf("/proc/%d/exe", pid))
		if !matchesFCSExecutable(args[0], exeTarget, selfExe) {
			return false
		}
		for _, a := range args[1:] {
			if a == "serve" || a == "start" {
				return true
			}
		}
		return false
	}

	// macOS / BSD fallback via ps with strict timeout.
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	out, err := exec.CommandContext(ctx, "ps", "-p", strconv.Itoa(pid), "-o", "stat=,args=").Output()
	if err != nil {
		return false
	}
	line := strings.TrimSpace(string(out))
	if line == "" {
		return false
	}
	fields := strings.Fields(line)
	if len(fields) < 2 {
		return false
	}
	if strings.HasPrefix(fields[0], "Z") {
		return false
	}
	if !matchesFCSExecutable(fields[1], "", selfExe) {
		return false
	}
	for _, a := range fields[2:] {
		if a == "serve" || a == "start" {
			return true
		}
	}
	return false
}

func terminateTrackedProcess(pid int) error {
	if !isFCSProcessRunning(pid) {
		return nil
	}
	if err := syscall.Kill(pid, syscall.SIGTERM); err != nil && !errors.Is(err, syscall.ESRCH) {
		return fmt.Errorf("send SIGTERM to pid %d: %w", pid, err)
	}
	deadline := time.Now().Add(5 * time.Second)
	for time.Now().Before(deadline) {
		if !isFCSProcessRunning(pid) {
			return nil
		}
		time.Sleep(50 * time.Millisecond)
	}
	if err := syscall.Kill(pid, syscall.SIGKILL); err != nil && !errors.Is(err, syscall.ESRCH) {
		return fmt.Errorf("send SIGKILL to pid %d: %w", pid, err)
	}
	killDeadline := time.Now().Add(2 * time.Second)
	for time.Now().Before(killDeadline) {
		if !isFCSProcessRunning(pid) {
			return nil
		}
		time.Sleep(50 * time.Millisecond)
	}
	return fmt.Errorf("process %d did not terminate", pid)
}

func watchShutdownSignals(ctx context.Context, cancel context.CancelFunc) {
	ch := make(chan os.Signal, 2)
	signal.Notify(ch, os.Interrupt, syscall.SIGTERM)
	go func() {
		defer signal.Stop(ch)
		select {
		case <-ch:
			cancel()
		case <-ctx.Done():
		}
	}()
}
