package main

import (
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"fmt"
	"net"
	"net/http"
	"net/http/httptest"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
	"time"
)

func initGoCacheEnv() (gopath, gomodcache, gocache string) {
	if out, err := exec.Command("go", "env", "GOPATH", "GOMODCACHE", "GOCACHE").Output(); err == nil {
		lines := strings.Split(strings.TrimSpace(string(out)), "\n")
		if len(lines) == 3 {
			return strings.TrimSpace(lines[0]), strings.TrimSpace(lines[1]), strings.TrimSpace(lines[2])
		}
	}
	return "", "", ""
}

var (
	hostGOPATH, hostGOMODCACHE, hostGOCACHE = initGoCacheEnv()
)

func isolateEnv(t *testing.T) string {
	t.Helper()
	// Ensure host Go build/module caches are resolved before overriding HOME.
	if hostGOMODCACHE != "" {
		t.Setenv("GOMODCACHE", hostGOMODCACHE)
	}
	if hostGOCACHE != "" {
		t.Setenv("GOCACHE", hostGOCACHE)
	}
	if hostGOPATH != "" {
		t.Setenv("GOPATH", hostGOPATH)
	}
	home := t.TempDir()
	t.Setenv("HOME", home)
	t.Setenv("XDG_CONFIG_HOME", "")
	t.Setenv("XDG_DATA_HOME", "")
	t.Setenv("XDG_STATE_HOME", "")
	t.Setenv("FOCUSCORE_ADDR", "")
	t.Setenv("FOCUSCORE_DB", "")
	t.Setenv("SYNC_AUTH_TOKEN", "")
	if runtime.GOOS == "windows" {
		t.Setenv("LOCALAPPDATA", filepath.Join(home, "AppData", "Local"))
	}
	return home
}

func freeLoopbackAddr(t *testing.T) string {
	t.Helper()
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("allocate free port: %v", err)
	}
	addr := ln.Addr().String()
	_ = ln.Close()
	return addr
}

func buildTestFCS(t *testing.T, ver string) string {
	t.Helper()
	binDir := filepath.Join(t.TempDir(), "bin")
	if err := os.MkdirAll(binDir, 0o755); err != nil {
		t.Fatalf("mkdir bin: %v", err)
	}
	name := "fcs"
	if runtime.GOOS == "windows" {
		name = "fcs.exe"
	}
	outPath := filepath.Join(binDir, name)
	cmd := exec.Command("go", "build", "-ldflags", "-X main.version="+ver, "-o", outPath, ".")
	out, err := cmd.CombinedOutput()
	if err != nil {
		t.Fatalf("go build fcs failed: %v\n%s", err, string(out))
	}
	return outPath
}

func runSubcommand(t *testing.T, exe string, args ...string) (string, int) {
	t.Helper()
	cmd := exec.Command(exe, args...)
	out, err := cmd.CombinedOutput()
	if err == nil {
		return string(out), 0
	}
	var exitErr *exec.ExitError
	if errors.As(err, &exitErr) {
		return string(out), exitErr.ExitCode()
	}
	t.Fatalf("exec %v failed: %v", args, err)
	return "", 1
}

func TestConfigPathsAndPermissionsAndEnvOverrides(t *testing.T) {
	home := isolateEnv(t)

	linuxPaths, err := resolvePathsForOS("linux")
	if err != nil {
		t.Fatalf("resolvePathsForOS linux: %v", err)
	}
	if linuxPaths.ConfigFile != filepath.Join(home, ".config", "focuscore", "server.json") {
		t.Fatalf("unexpected linux config path: %s", linuxPaths.ConfigFile)
	}
	if linuxPaths.DataDir != filepath.Join(home, ".local", "share", "focuscore") {
		t.Fatalf("unexpected linux data dir: %s", linuxPaths.DataDir)
	}
	if linuxPaths.LogFile != filepath.Join(home, ".local", "state", "focuscore", "server.log") {
		t.Fatalf("unexpected linux log path: %s", linuxPaths.LogFile)
	}

	darwinPaths, err := resolvePathsForOS("darwin")
	if err != nil {
		t.Fatalf("resolvePathsForOS darwin: %v", err)
	}
	if darwinPaths.ConfigFile != filepath.Join(home, "Library", "Application Support", "FocusCore", "server.json") {
		t.Fatalf("unexpected darwin config path: %s", darwinPaths.ConfigFile)
	}
	if darwinPaths.LogFile != filepath.Join(home, "Library", "Logs", "FocusCore", "server.log") {
		t.Fatalf("unexpected darwin log path: %s", darwinPaths.LogFile)
	}

	winPaths, err := resolvePathsForOS("windows")
	if err != nil {
		t.Fatalf("resolvePathsForOS windows: %v", err)
	}
	if winPaths.ConfigFile != filepath.Join(home, "AppData", "Local", "FocusCore", "server.json") {
		t.Fatalf("unexpected windows config path: %s", winPaths.ConfigFile)
	}

	tok1, err := generateToken()
	if err != nil {
		t.Fatalf("generateToken: %v", err)
	}
	tok2, err := generateToken()
	if err != nil {
		t.Fatalf("generateToken: %v", err)
	}
	if len(tok1) != 64 || tok1 == tok2 {
		t.Fatalf("unexpected generated tokens: %q / %q", tok1, tok2)
	}

	paths, err := resolvePaths()
	if err != nil {
		t.Fatalf("resolvePaths: %v", err)
	}
	cfg := Config{Bind: "127.0.0.1:9090", Token: tok1, DBPath: paths.DBFile}
	if err := saveConfigFile(paths, cfg); err != nil {
		t.Fatalf("saveConfigFile: %v", err)
	}

	if runtime.GOOS != "windows" {
		info, err := os.Stat(paths.ConfigFile)
		if err != nil {
			t.Fatalf("stat config: %v", err)
		}
		if info.Mode().Perm() != 0o600 {
			t.Fatalf("config file mode = %o, want 0600", info.Mode().Perm())
		}
		dirInfo, err := os.Stat(paths.ConfigDir)
		if err != nil {
			t.Fatalf("stat config dir: %v", err)
		}
		if dirInfo.Mode().Perm() != 0o700 {
			t.Fatalf("config dir mode = %o, want 0700", dirInfo.Mode().Perm())
		}
	}

	t.Setenv("FOCUSCORE_ADDR", "127.0.0.1:9999")
	t.Setenv("FOCUSCORE_DB", filepath.Join(home, "custom.db"))
	t.Setenv("SYNC_AUTH_TOKEN", "override-token")

	eff, err := resolveEffectiveConfig(paths, false)
	if err != nil {
		t.Fatalf("resolveEffectiveConfig: %v", err)
	}
	if eff.Bind != "127.0.0.1:9999" || eff.Token != "override-token" || eff.DBPath != filepath.Join(home, "custom.db") {
		t.Fatalf("env overrides did not apply: %+v", eff)
	}
}

func TestValidateBindAndToken(t *testing.T) {
	if err := validateBindAndToken("0.0.0.0:5123", "", false); err == nil {
		t.Fatal("expected non-loopback bind with empty token to fail")
	}
	if err := validateBindAndToken(":5123", "", false); err == nil {
		t.Fatal("expected wildcard :5123 with empty token to fail")
	}
	if err := validateBindAndToken("192.168.1.20:5123", "", false); err == nil {
		t.Fatal("expected LAN IP bind with empty token to fail")
	}
	if err := validateBindAndToken("127.0.0.1:5123", "", false); err != nil {
		t.Fatalf("loopback with empty token should be allowed: %v", err)
	}
	if err := validateBindAndToken("0.0.0.0:5123", "secret", false); err != nil {
		t.Fatalf("non-loopback with token should be allowed: %v", err)
	}
}

func TestInstallStatusStartRestartStopUninstallLifecycle(t *testing.T) {
	_ = isolateEnv(t)
	exe := buildTestFCS(t, "v0.3.10-test")
	addr := freeLoopbackAddr(t)

	out, code := runSubcommand(t, exe, "install", "--yes", "--no-autostart", "--bind", addr)
	if code != 0 {
		t.Fatalf("fcs install failed (%d):\n%s", code, out)
	}
	if !strings.Contains(out, "FocusCore sync server installed and running.") {
		t.Fatalf("unexpected install output:\n%s", out)
	}
	if !strings.Contains(out, "Scan to connect:") || !strings.Contains(out, "Pairing URI:  focuscore://pair?") {
		t.Fatalf("expected QR pairing section in install output:\n%s", out)
	}

	// Ensure server stays down if test fails mid-way.
	t.Cleanup(func() {
		if _, err := os.Stat(exe); err == nil {
			_ = exec.Command(exe, "stop").Run()
		}
	})

	paths, err := resolvePaths()
	if err != nil {
		t.Fatalf("resolvePaths: %v", err)
	}
	cfg, exists, err := loadConfigFile(paths.ConfigFile)
	if err != nil || !exists {
		t.Fatalf("expected config file at %s (exists=%v, err=%v)", paths.ConfigFile, exists, err)
	}
	if cfg.Bind != addr || len(cfg.Token) < 32 {
		t.Fatalf("unexpected config contents: %+v", cfg)
	}

	// Verify /health and authenticated /sync.
	resp, err := http.Get("http://" + addr + "/health")
	if err != nil {
		t.Fatalf("GET /health failed: %v", err)
	}
	_ = resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("/health status = %d, want 200", resp.StatusCode)
	}

	unauthReq, _ := http.NewRequest(http.MethodPost, "http://"+addr+"/sync", strings.NewReader(`{"last_sync":0}`))
	unauthResp, err := http.DefaultClient.Do(unauthReq)
	if err != nil {
		t.Fatalf("unauthed /sync failed: %v", err)
	}
	_ = unauthResp.Body.Close()
	if unauthResp.StatusCode != http.StatusUnauthorized {
		t.Fatalf("unauthed /sync status = %d, want 401", unauthResp.StatusCode)
	}

	authReq, _ := http.NewRequest(http.MethodPost, "http://"+addr+"/sync", strings.NewReader(`{"last_sync":0}`))
	authReq.Header.Set("Authorization", "Bearer "+cfg.Token)
	authResp, err := http.DefaultClient.Do(authReq)
	if err != nil {
		t.Fatalf("authed /sync failed: %v", err)
	}
	_ = authResp.Body.Close()
	if authResp.StatusCode != http.StatusOK {
		t.Fatalf("authed /sync status = %d, want 200", authResp.StatusCode)
	}

	// Starting while already running should exit 0 and report already running.
	startOut, code := runSubcommand(t, exe, "start")
	if code != 0 || !strings.Contains(startOut, "already running") {
		t.Fatalf("expected idempotent start exit=0 'already running', got code=%d:\n%s", code, startOut)
	}

	// Status should report running, bind, token, paths, version.
	statusOut, code := runSubcommand(t, exe, "status")
	if code != 0 {
		t.Fatalf("fcs status failed (%d):\n%s", code, statusOut)
	}
	for _, want := range []string{"running", addr, cfg.Token, paths.ConfigFile, paths.DataDir, "v0.3.10-test", "Autostart:", "Pair a phone: fcs pair"} {
		if !strings.Contains(statusOut, want) {
			t.Fatalf("fcs status output missing %q:\n%s", want, statusOut)
		}
	}
	if strings.ContainsAny(statusOut, "█▀▄") {
		t.Fatalf("fcs status should not contain QR blocks:\n%s", statusOut)
	}

	// Server log must never contain the Bearer token.
	if logBytes, err := os.ReadFile(paths.LogFile); err == nil && strings.Contains(string(logBytes), cfg.Token) {
		t.Fatalf("server log unexpectedly contains auth token")
	}

	pidBefore, err := readPIDFile(paths.PIDFile)
	if err != nil || pidBefore <= 0 {
		t.Fatalf("readPIDFile failed: pid=%d err=%v", pidBefore, err)
	}

	// Restart replaces the process cleanly.
	restartOut, code := runSubcommand(t, exe, "restart")
	if code != 0 {
		t.Fatalf("fcs restart failed (%d):\n%s", code, restartOut)
	}
	pidAfter, err := readPIDFile(paths.PIDFile)
	if err != nil || pidAfter <= 0 || pidAfter == pidBefore {
		t.Fatalf("expected new PID after restart (before=%d, after=%d, err=%v)", pidBefore, pidAfter, err)
	}

	// Stop cleans PID and shuts down listener.
	stopOut, code := runSubcommand(t, exe, "stop")
	if code != 0 {
		t.Fatalf("fcs stop failed (%d):\n%s", code, stopOut)
	}
	if _, err := os.Stat(paths.PIDFile); !errors.Is(err, os.ErrNotExist) {
		t.Fatalf("expected PID file removed after stop, stat err=%v", err)
	}
	statusAfterStop, code := runSubcommand(t, exe, "status")
	if code != 0 || !strings.Contains(statusAfterStop, "stopped") {
		t.Fatalf("expected stopped status after stop, got code=%d:\n%s", code, statusAfterStop)
	}

	// Start again then uninstall (default preserves config & DB, removes binary).
	if out, code := runSubcommand(t, exe, "start"); code != 0 {
		t.Fatalf("fcs start failed (%d):\n%s", code, out)
	}
	uninstallOut, code := runSubcommand(t, exe, "uninstall")
	if code != 0 {
		t.Fatalf("fcs uninstall failed (%d):\n%s", code, uninstallOut)
	}
	if _, err := os.Stat(paths.ConfigFile); err != nil {
		t.Fatalf("default uninstall should preserve config file: %v", err)
	}
	if _, err := os.Stat(paths.DBFile); err != nil {
		t.Fatalf("default uninstall should preserve DB file: %v", err)
	}
	if runtime.GOOS != "windows" {
		if _, err := os.Stat(exe); !errors.Is(err, os.ErrNotExist) {
			t.Fatalf("expected binary removed after uninstall, stat err=%v", err)
		}
	}

	// Verify purge uninstall removes config/data/logs too.
	exe2 := buildTestFCS(t, "v0.3.10-test")
	purgeOut, code := runSubcommand(t, exe2, "uninstall", "--purge")
	if code != 0 {
		t.Fatalf("fcs uninstall --purge failed (%d):\n%s", code, purgeOut)
	}
	if _, err := os.Stat(paths.ConfigFile); !errors.Is(err, os.ErrNotExist) {
		t.Fatalf("expected config file purged, stat err=%v", err)
	}
	if _, err := os.Stat(paths.DBFile); !errors.Is(err, os.ErrNotExist) {
		t.Fatalf("expected DB file purged, stat err=%v", err)
	}
}

func TestStalePIDDetectionAndCleanup(t *testing.T) {
	_ = isolateEnv(t)
	paths, err := resolvePaths()
	if err != nil {
		t.Fatalf("resolvePaths: %v", err)
	}
	if err := ensureAppDirs(paths); err != nil {
		t.Fatalf("ensureAppDirs: %v", err)
	}

	// 1. Dead PID (spawn a tiny process and wait for it to finish).
	deadCmd := exec.Command("sh", "-c", "exit 0")
	if runtime.GOOS == "windows" {
		deadCmd = exec.Command("cmd.exe", "/c", "exit 0")
	}
	if err := deadCmd.Run(); err != nil {
		t.Fatalf("run dead helper: %v", err)
	}
	if err := writePIDFile(paths.PIDFile, deadCmd.Process.Pid); err != nil {
		t.Fatalf("writePIDFile: %v", err)
	}
	running, _, cleaned := inspectServerStatus(paths)
	if running || !cleaned {
		t.Fatalf("expected stale dead PID cleaned (running=%v, cleaned=%v)", running, cleaned)
	}
	if _, err := os.Stat(paths.PIDFile); !errors.Is(err, os.ErrNotExist) {
		t.Fatalf("expected stale PID file removed")
	}

	// 2. Live unrelated process PID must be treated as stale and NOT killed.
	if runtime.GOOS != "windows" {
		otherCmd := exec.Command("sleep", "30")
		if err := otherCmd.Start(); err != nil {
			t.Fatalf("start sleep: %v", err)
		}
		defer func() {
			_ = otherCmd.Process.Kill()
			_ = otherCmd.Wait()
		}()
		if err := writePIDFile(paths.PIDFile, otherCmd.Process.Pid); err != nil {
			t.Fatalf("writePIDFile: %v", err)
		}
		var out bytes.Buffer
		code := runCLI([]string{"status"}, &out, &out)
		if code != 0 {
			t.Fatalf("status returned %d: %s", code, out.String())
		}
		if !strings.Contains(out.String(), "cleaned stale PID") {
			t.Fatalf("expected stale PID cleanup message, got:\n%s", out.String())
		}
		// Verify sleep process was NOT killed by status/stop.
		if err := writePIDFile(paths.PIDFile, otherCmd.Process.Pid); err != nil {
			t.Fatalf("writePIDFile: %v", err)
		}
		out.Reset()
		code = runCLI([]string{"stop"}, &out, &out)
		if code != 0 {
			t.Fatalf("stop returned %d: %s", code, out.String())
		}
		// Give a brief moment and confirm sleep is still alive.
		time.Sleep(50 * time.Millisecond)
		if _, err := os.Stat(fmt.Sprintf("/proc/%d", otherCmd.Process.Pid)); runtime.GOOS == "linux" && err != nil {
			t.Fatalf("unrelated process %d should still be alive: %v", otherCmd.Process.Pid, err)
		}
	}

	// 3. Malformed PID file.
	if err := os.WriteFile(paths.PIDFile, []byte("not-a-pid\n"), 0o600); err != nil {
		t.Fatalf("write malformed pid: %v", err)
	}
	running, _, cleaned = inspectServerStatus(paths)
	if running || !cleaned {
		t.Fatalf("expected malformed PID file cleaned (running=%v, cleaned=%v)", running, cleaned)
	}
}

func TestAutostartTemplates(t *testing.T) {
	unit := renderSystemdUnit("/home/alice/.local/bin/fcs")
	if !strings.Contains(unit, "ExecStart=/home/alice/.local/bin/fcs serve") ||
		!strings.Contains(unit, "WantedBy=default.target") {
		t.Fatalf("unexpected systemd unit:\n%s", unit)
	}

	unitSpaces := renderSystemdUnit("/home/alice/my apps/fcs")
	if !strings.Contains(unitSpaces, `ExecStart="/home/alice/my apps/fcs" serve`) {
		t.Fatalf("expected quoted ExecStart for path with spaces:\n%s", unitSpaces)
	}

	plist, err := renderLaunchdPlist("/Users/alice/.local/bin/fcs", "/Users/alice/Library/Logs/FocusCore/server.log")
	if err != nil {
		t.Fatalf("renderLaunchdPlist: %v", err)
	}
	if !strings.Contains(plist, "<string>com.focuscore.server</string>") ||
		!strings.Contains(plist, "<string>serve</string>") ||
		!strings.Contains(plist, "<true/>") {
		t.Fatalf("unexpected launchd plist:\n%s", plist)
	}
}

func TestUpdateChecksumVerificationAndRunningReplacement(t *testing.T) {
	_ = isolateEnv(t)

	assetName, err := releaseAssetName(runtime.GOOS, runtime.GOARCH)
	if err != nil {
		t.Fatalf("releaseAssetName: %v", err)
	}

	oldExe := buildTestFCS(t, "v0.3.10")
	newExeSource := buildTestFCS(t, "v9.9.9")
	newBytes, err := os.ReadFile(newExeSource)
	if err != nil {
		t.Fatalf("read new binary: %v", err)
	}
	sumBytes := sha256.Sum256(newBytes)
	goodHex := hex.EncodeToString(sumBytes[:])
	badHex := strings.Repeat("0", 64)

	var currentSums string
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/releases/latest":
			http.Redirect(w, r, "/releases/tag/v9.9.9", http.StatusFound)
		case "/releases/download/v9.9.9/" + checksumsAssetName:
			_, _ = w.Write([]byte(currentSums))
		case "/releases/download/v9.9.9/" + assetName:
			_, _ = w.Write(newBytes)
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	// Start old server so we test running update (stop -> replace -> restart).
	addr := freeLoopbackAddr(t)
	if out, code := runSubcommand(t, oldExe, "install", "--yes", "--no-autostart", "--bind", addr); code != 0 {
		t.Fatalf("install old binary failed (%d): %s", code, out)
	}
	t.Cleanup(func() {
		if _, err := os.Stat(oldExe); err == nil {
			_ = exec.Command(oldExe, "stop").Run()
		}
	})

	paths, err := resolvePaths()
	if err != nil {
		t.Fatalf("resolvePaths: %v", err)
	}
	cfgBefore, _, err := loadConfigFile(paths.ConfigFile)
	if err != nil {
		t.Fatalf("loadConfigFile: %v", err)
	}

	// 1. Mismatched checksum must fail without touching oldExe or stopping server.
	currentSums = fmt.Sprintf("%s  %s\n", badHex, assetName)
	if _, _, err := performUpdate(paths, updateOptions{
		BaseURL: srv.URL + "/releases",
		ExePath: oldExe,
		Force:   true,
	}); err == nil || !strings.Contains(err.Error(), "checksum mismatch") {
		t.Fatalf("expected checksum mismatch error, got: %v", err)
	}

	// 2. Missing asset in checksums must fail cleanly.
	currentSums = fmt.Sprintf("%s  other-binary\n", goodHex)
	if _, _, err := performUpdate(paths, updateOptions{
		BaseURL: srv.URL + "/releases",
		ExePath: oldExe,
		Force:   true,
	}); err == nil || !strings.Contains(err.Error(), "not found") {
		t.Fatalf("expected missing checksum entry error, got: %v", err)
	}

	// 3. Valid checksum must stop running server, replace binary, restart new version, preserve config/data.
	currentSums = fmt.Sprintf("%s  %s\n", goodHex, assetName)
	tag, changed, err := performUpdate(paths, updateOptions{
		BaseURL: srv.URL + "/releases",
		ExePath: oldExe,
		Force:   true,
	})
	if err != nil {
		t.Fatalf("performUpdate failed: %v", err)
	}
	if !changed || tag != "v9.9.9" {
		t.Fatalf("unexpected update result: tag=%q changed=%v", tag, changed)
	}

	verOut, code := runSubcommand(t, oldExe, "version")
	if code != 0 || !strings.Contains(verOut, "v9.9.9") {
		t.Fatalf("expected updated binary version v9.9.9, got code=%d out=%q", code, verOut)
	}

	statusOut, code := runSubcommand(t, oldExe, "status")
	if code != 0 || !strings.Contains(statusOut, "running") || !strings.Contains(statusOut, "v9.9.9") {
		t.Fatalf("expected updated server running with v9.9.9, got code=%d:\n%s", code, statusOut)
	}

	cfgAfter, _, err := loadConfigFile(paths.ConfigFile)
	if err != nil {
		t.Fatalf("loadConfigFile after update: %v", err)
	}
	if cfgAfter != cfgBefore {
		t.Fatalf("config changed during update: before=%+v after=%+v", cfgBefore, cfgAfter)
	}
}

func TestUnknownCommandAndHelpAndVersion(t *testing.T) {
	var out, errBuf bytes.Buffer
	if code := runCLI([]string{"version"}, &out, &errBuf); code != 0 || !strings.Contains(out.String(), "fcs ") {
		t.Fatalf("version failed: code=%d out=%q err=%q", code, out.String(), errBuf.String())
	}

	out.Reset()
	errBuf.Reset()
	if code := runCLI([]string{"help"}, &out, &errBuf); code != 0 || !strings.Contains(out.String(), "Usage:") {
		t.Fatalf("help failed: code=%d out=%q err=%q", code, out.String(), errBuf.String())
	}

	out.Reset()
	errBuf.Reset()
	if code := runCLI([]string{"not-a-command"}, &out, &errBuf); code == 0 || !strings.Contains(errBuf.String(), "Usage:") {
		t.Fatalf("unknown command should exit non-zero and print help: code=%d err=%q", code, errBuf.String())
	}

	// Ensure autostart invalid action exits non-zero.
	out.Reset()
	errBuf.Reset()
	if code := runCLI([]string{"autostart", "bogus"}, &out, &errBuf); code == 0 {
		t.Fatalf("autostart bogus should exit non-zero")
	}
}
