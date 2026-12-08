package main

import (
	"errors"
	"fmt"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"strings"
	"time"
)

func readPIDFile(path string) (int, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return 0, err
	}
	raw := strings.TrimSpace(string(data))
	if raw == "" {
		return 0, errors.New("empty pid file")
	}
	pid, err := strconv.Atoi(raw)
	if err != nil || pid <= 0 {
		return 0, fmt.Errorf("invalid pid %q", raw)
	}
	return pid, nil
}

func writePIDFile(path string, pid int) error {
	if err := ensurePrivateDir(filepath.Dir(path)); err != nil {
		return err
	}
	return writeFileAtomic(path, []byte(strconv.Itoa(pid)+"\n"), 0o600)
}

func removePIDFileIfMatch(path string, pid int) {
	cur, err := readPIDFile(path)
	if err != nil {
		return
	}
	if cur == pid {
		_ = os.Remove(path)
	}
}

func inspectServerStatus(paths Paths) (running bool, pid int, staleCleaned bool) {
	p, err := readPIDFile(paths.PIDFile)
	if err != nil {
		if !errors.Is(err, os.ErrNotExist) {
			_ = os.Remove(paths.PIDFile)
			return false, 0, true
		}
		return false, 0, false
	}
	if !isFCSProcessRunning(p) {
		_ = os.Remove(paths.PIDFile)
		return false, 0, true
	}
	return true, p, false
}

func probeHealth(bind string, timeout time.Duration) error {
	urls := healthCheckURLs(bind)
	if len(urls) == 0 {
		return fmt.Errorf("cannot derive health URL from %q", bind)
	}
	client := &http.Client{Timeout: timeout}
	var lastErr error
	for _, u := range urls {
		resp, err := client.Get(u)
		if err != nil {
			lastErr = err
			continue
		}
		_ = resp.Body.Close()
		if resp.StatusCode == http.StatusOK {
			return nil
		}
		lastErr = fmt.Errorf("unexpected status %d from %s", resp.StatusCode, u)
	}
	if lastErr == nil {
		lastErr = errors.New("health check failed")
	}
	return lastErr
}

func readLogTail(logPath string, maxLines int) string {
	data, err := os.ReadFile(logPath)
	if err != nil || len(data) == 0 {
		return ""
	}
	lines := strings.Split(strings.TrimRight(string(data), "\r\n"), "\n")
	if len(lines) > maxLines {
		lines = lines[len(lines)-maxLines:]
	}
	return strings.Join(lines, "\n")
}

func startBackground(paths Paths, cfg RuntimeConfig) (int, error) {
	if err := validateBindAndToken(cfg.Bind, cfg.Token, false); err != nil {
		return 0, err
	}
	if err := ensureAppDirs(paths); err != nil {
		return 0, err
	}

	logFile, err := os.OpenFile(paths.LogFile, os.O_CREATE|os.O_WRONLY|os.O_APPEND, 0o600)
	if err != nil {
		return 0, fmt.Errorf("open log file %s: %w", paths.LogFile, err)
	}

	exePath, err := os.Executable()
	if err != nil {
		_ = logFile.Close()
		return 0, fmt.Errorf("locate current executable: %w", err)
	}

	cmd := exec.Command(exePath, "serve")
	cmd.Dir = paths.DataDir
	cmd.Stdout = logFile
	cmd.Stderr = logFile
	cmd.SysProcAttr = detachedSysProcAttr()

	if err := cmd.Start(); err != nil {
		_ = logFile.Close()
		return 0, fmt.Errorf("start background server: %w", err)
	}
	_ = logFile.Close()

	pid := cmd.Process.Pid
	if err := writePIDFile(paths.PIDFile, pid); err != nil {
		_ = terminateTrackedProcess(pid)
		return 0, fmt.Errorf("write pid file: %w", err)
	}

	waitCh := make(chan error, 1)
	go func() {
		waitCh <- cmd.Wait()
	}()

	deadline := time.Now().Add(5 * time.Second)
	for {
		if err := probeHealth(cfg.Bind, 300*time.Millisecond); err == nil {
			return pid, nil
		}
		select {
		case exitErr := <-waitCh:
			removePIDFileIfMatch(paths.PIDFile, pid)
			tail := readLogTail(paths.LogFile, 10)
			if tail != "" {
				return 0, fmt.Errorf("server exited before becoming healthy (%v)\nlog tail (%s):\n%s", exitErr, paths.LogFile, tail)
			}
			return 0, fmt.Errorf("server exited before becoming healthy: %v", exitErr)
		default:
		}
		if time.Now().After(deadline) {
			_ = terminateTrackedProcess(pid)
			removePIDFileIfMatch(paths.PIDFile, pid)
			tail := readLogTail(paths.LogFile, 10)
			if tail != "" {
				return 0, fmt.Errorf("server did not pass health check within 5s\nlog tail (%s):\n%s", paths.LogFile, tail)
			}
			return 0, errors.New("server did not pass health check within 5s")
		}
		time.Sleep(50 * time.Millisecond)
	}
}

func stopProcess(paths Paths, pid int) error {
	if handled, err := maybeStopServiceManager(pid); handled {
		removePIDFileIfMatch(paths.PIDFile, pid)
		return err
	}
	if err := terminateTrackedProcess(pid); err != nil {
		return err
	}
	removePIDFileIfMatch(paths.PIDFile, pid)
	return nil
}
