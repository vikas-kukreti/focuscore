package main

import (
	"bufio"
	"bytes"
	"context"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/hex"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"time"
)

const (
	defaultReleaseBaseURL = "https://github.com/vikas-kukreti/focuscore/releases"
	checksumsAssetName    = "focuscore-server-SHA256SUMS"
)

func releaseAssetName(goos, goarch string) (string, error) {
	switch goos {
	case "linux", "darwin":
		if goarch != "amd64" && goarch != "arm64" {
			return "", fmt.Errorf("unsupported architecture %s/%s", goos, goarch)
		}
		return fmt.Sprintf("fcs-%s-%s", goos, goarch), nil
	case "windows":
		if goarch != "amd64" {
			return "", fmt.Errorf("unsupported architecture %s/%s", goos, goarch)
		}
		return "fcs-windows-amd64.exe", nil
	default:
		return "", fmt.Errorf("unsupported operating system %s", goos)
	}
}

func normalizeVersionTag(v string) string {
	v = strings.TrimSpace(v)
	return strings.TrimPrefix(v, "v")
}

func formatReleaseTag(v string) string {
	v = strings.TrimSpace(v)
	if v == "" {
		return ""
	}
	if !strings.HasPrefix(v, "v") {
		return "v" + v
	}
	return v
}

func resolveLatestTag(ctx context.Context, client *http.Client, releaseBaseURL string) (string, error) {
	noRedirectClient := *client
	noRedirectClient.CheckRedirect = func(_ *http.Request, _ []*http.Request) error {
		return http.ErrUseLastResponse
	}

	latestURL := strings.TrimRight(releaseBaseURL, "/") + "/latest"
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, latestURL, nil)
	if err != nil {
		return "", err
	}
	req.Header.Set("User-Agent", "focuscore-fcs/"+version)

	resp, err := noRedirectClient.Do(req)
	if err != nil {
		return "", fmt.Errorf("check latest release: %w", err)
	}
	defer resp.Body.Close()

	if resp.StatusCode >= 300 && resp.StatusCode < 400 {
		loc := strings.TrimSpace(resp.Header.Get("Location"))
		if loc == "" {
			return "", errors.New("latest release redirect missing Location header")
		}
		parsed, err := url.Parse(loc)
		if err != nil {
			return "", fmt.Errorf("parse redirect URL %q: %w", loc, err)
		}
		trimmed := strings.TrimSuffix(parsed.Path, "/")
		idx := strings.LastIndex(trimmed, "/")
		if idx < 0 || idx == len(trimmed)-1 {
			return "", fmt.Errorf("unexpected release redirect path %q", parsed.Path)
		}
		return trimmed[idx+1:], nil
	}

	if resp.StatusCode == http.StatusOK {
		body, err := io.ReadAll(io.LimitReader(resp.Body, 1024))
		if err != nil {
			return "", err
		}
		tag := strings.TrimSpace(string(body))
		if tag != "" {
			return tag, nil
		}
	}

	return "", fmt.Errorf("check latest release: unexpected HTTP %d", resp.StatusCode)
}

func downloadToFile(ctx context.Context, client *http.Client, downloadURL, destPath string) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, downloadURL, nil)
	if err != nil {
		return err
	}
	req.Header.Set("User-Agent", "focuscore-fcs/"+version)

	resp, err := client.Do(req)
	if err != nil {
		return fmt.Errorf("download %s: %w", downloadURL, err)
	}
	defer resp.Body.Close()

	if resp.StatusCode != http.StatusOK {
		return fmt.Errorf("download %s: HTTP %d", downloadURL, resp.StatusCode)
	}

	f, err := os.OpenFile(destPath, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o600)
	if err != nil {
		return err
	}
	defer f.Close()

	if _, err := io.Copy(f, resp.Body); err != nil {
		return fmt.Errorf("write %s: %w", destPath, err)
	}
	return f.Close()
}

func parseSHA256Sums(data []byte, assetName string) (string, error) {
	scanner := bufio.NewScanner(bytes.NewReader(data))
	for scanner.Scan() {
		line := strings.TrimSpace(scanner.Text())
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		fields := strings.Fields(line)
		if len(fields) < 2 {
			continue
		}
		sum := strings.ToLower(strings.TrimSpace(fields[0]))
		name := strings.TrimPrefix(strings.TrimSpace(fields[1]), "*")
		if filepath.Base(name) == assetName || name == assetName {
			if len(sum) != 64 {
				return "", fmt.Errorf("invalid sha256 digest length for %s", assetName)
			}
			if _, err := hex.DecodeString(sum); err != nil {
				return "", fmt.Errorf("invalid sha256 hex for %s: %w", assetName, err)
			}
			return sum, nil
		}
	}
	if err := scanner.Err(); err != nil {
		return "", err
	}
	return "", fmt.Errorf("checksum for %s not found in %s", assetName, checksumsAssetName)
}

func verifyFileSHA256(path, expectedHex string) error {
	f, err := os.Open(path)
	if err != nil {
		return err
	}
	defer f.Close()

	h := sha256.New()
	if _, err := io.Copy(h, f); err != nil {
		return err
	}
	actual := hex.EncodeToString(h.Sum(nil))
	if subtle.ConstantTimeCompare([]byte(actual), []byte(strings.ToLower(expectedHex))) != 1 {
		return fmt.Errorf("checksum mismatch: expected %s, got %s", expectedHex, actual)
	}
	return nil
}

func copyFileContents(srcPath, dstPath string, perm os.FileMode) error {
	src, err := os.Open(srcPath)
	if err != nil {
		return err
	}
	defer src.Close()

	dst, err := os.OpenFile(dstPath, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, perm)
	if err != nil {
		return err
	}
	defer dst.Close()

	if _, err := io.Copy(dst, src); err != nil {
		return err
	}
	if err := dst.Sync(); err != nil {
		return err
	}
	return dst.Close()
}

func replaceExecutable(exePath, newBinPath string) error {
	dir := filepath.Dir(exePath)
	if runtime.GOOS == "windows" {
		staged := filepath.Join(dir, fmt.Sprintf(".fcs-new-%d.exe", os.Getpid()))
		if err := copyFileContents(newBinPath, staged, 0o755); err != nil {
			return fmt.Errorf("stage updated binary: %w", err)
		}
		oldPath := exePath + ".old"
		_ = os.Remove(oldPath)

		if err := os.Rename(exePath, oldPath); err != nil {
			_ = os.Remove(staged)
			return fmt.Errorf("move current binary aside: %w", err)
		}
		if err := os.Rename(staged, exePath); err != nil {
			_ = os.Rename(oldPath, exePath)
			_ = os.Remove(staged)
			return fmt.Errorf("install updated binary: %w", err)
		}
		scheduleWindowsDelete(oldPath, "")
		return nil
	}

	tmp, err := os.CreateTemp(dir, ".fcs-update-*")
	if err != nil {
		return fmt.Errorf("create staged binary in %s: %w", dir, err)
	}
	tmpPath := tmp.Name()
	_ = tmp.Close()
	defer os.Remove(tmpPath)

	if err := copyFileContents(newBinPath, tmpPath, 0o755); err != nil {
		return fmt.Errorf("stage updated binary: %w", err)
	}
	if err := os.Chmod(tmpPath, 0o755); err != nil {
		return fmt.Errorf("chmod updated binary: %w", err)
	}
	if err := os.Rename(tmpPath, exePath); err != nil {
		return fmt.Errorf("replace %s: %w", exePath, err)
	}
	return nil
}

func scheduleWindowsDelete(filePath, purgeDir string) {
	if runtime.GOOS != "windows" {
		return
	}
	cmdStr := fmt.Sprintf(`ping -n 2 127.0.0.1 >nul & del /f /q "%s"`, filePath)
	if purgeDir != "" {
		cmdStr += fmt.Sprintf(` & rmdir /s /q "%s"`, purgeDir)
	} else {
		// Wait slightly longer or keep single line clean.
	}
	cmd := exec.Command("cmd.exe", "/c", cmdStr)
	cmd.SysProcAttr = detachedSysProcAttr()
	_ = cmd.Start()
}

type updateOptions struct {
	CheckOnly  bool
	Force      bool
	TargetTag  string
	BaseURL    string
	HTTPClient *http.Client
	ExePath    string
}

func performUpdate(paths Paths, opts updateOptions) (string, bool, error) {
	baseURL := opts.BaseURL
	if baseURL == "" {
		baseURL = defaultReleaseBaseURL
	}
	client := opts.HTTPClient
	if client == nil {
		client = &http.Client{Timeout: 60 * time.Second}
	}
	exePath := opts.ExePath
	if exePath == "" {
		p, err := os.Executable()
		if err != nil {
			return "", false, fmt.Errorf("locate executable: %w", err)
		}
		if resolved, err := filepath.EvalSymlinks(p); err == nil {
			p = resolved
		}
		exePath = p
	}

	assetName, err := releaseAssetName(runtime.GOOS, runtime.GOARCH)
	if err != nil {
		return "", false, err
	}

	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Minute)
	defer cancel()

	tag := formatReleaseTag(opts.TargetTag)
	if tag == "" {
		tag, err = resolveLatestTag(ctx, client, baseURL)
		if err != nil {
			return "", false, err
		}
	}

	if !opts.Force && version != "dev" && normalizeVersionTag(tag) == normalizeVersionTag(version) {
		return tag, false, nil
	}
	if opts.CheckOnly {
		return tag, true, nil
	}

	tmpDir, err := os.MkdirTemp("", "fcs-update-*")
	if err != nil {
		return "", false, fmt.Errorf("create temp dir: %w", err)
	}
	defer os.RemoveAll(tmpDir)

	sumsPath := filepath.Join(tmpDir, checksumsAssetName)
	binPath := filepath.Join(tmpDir, assetName)
	dlBase := strings.TrimRight(baseURL, "/") + "/download/" + url.PathEscape(tag)

	if err := downloadToFile(ctx, client, dlBase+"/"+checksumsAssetName, sumsPath); err != nil {
		return "", false, err
	}
	sumsData, err := os.ReadFile(sumsPath)
	if err != nil {
		return "", false, err
	}
	expectedSum, err := parseSHA256Sums(sumsData, assetName)
	if err != nil {
		return "", false, err
	}

	if err := downloadToFile(ctx, client, dlBase+"/"+assetName, binPath); err != nil {
		return "", false, err
	}
	if err := verifyFileSHA256(binPath, expectedSum); err != nil {
		return "", false, err
	}

	running, pid, _ := inspectServerStatus(paths)
	if running {
		if err := stopProcess(paths, pid); err != nil {
			return "", false, fmt.Errorf("stop running server before update: %w", err)
		}
	}

	if err := replaceExecutable(exePath, binPath); err != nil {
		return "", false, err
	}

	if running {
		cmd := exec.Command(exePath, "start")
		cmd.Stdout = os.Stdout
		cmd.Stderr = os.Stderr
		if err := cmd.Run(); err != nil {
			return tag, true, fmt.Errorf("binary updated to %s, but restarting server failed: %w", tag, err)
		}
	}

	return tag, true, nil
}

func isSafePurgeDir(dir string) bool {
	base := strings.ToLower(filepath.Base(dir))
	return base == "focuscore"
}

func removeOwnedDirContents(dir string) error {
	if !isSafePurgeDir(dir) {
		return fmt.Errorf("refusing to purge unexpected directory %s", dir)
	}
	if err := os.RemoveAll(dir); err != nil && !errors.Is(err, os.ErrNotExist) {
		return err
	}
	return nil
}

func performUninstall(paths Paths, exePath string, purge bool) error {
	if running, pid, _ := inspectServerStatus(paths); running {
		if err := stopProcess(paths, pid); err != nil {
			return fmt.Errorf("stop server: %w", err)
		}
	}

	cleanupAutostartOnUninstall(paths)
	_ = os.Remove(paths.PIDFile)

	if purge {
		if runtime.GOOS == "windows" {
			// Remove config/data/log files individually while fcs.exe is still open inside bin/.
			for _, f := range []string{
				paths.ConfigFile,
				paths.DBFile,
				paths.DBFile + "-wal",
				paths.DBFile + "-shm",
				paths.LogFile,
			} {
				_ = os.Remove(f)
			}
		} else {
			for _, d := range []string{paths.ConfigDir, paths.DataDir, paths.LogDir} {
				if err := removeOwnedDirContents(d); err != nil {
					return err
				}
			}
		}
	}

	if exePath == "" {
		return nil
	}

	if runtime.GOOS == "windows" {
		delPath := exePath + ".del"
		_ = os.Remove(delPath)
		target := exePath
		if err := os.Rename(exePath, delPath); err == nil {
			target = delPath
		}
		purgeDir := ""
		if purge && isSafePurgeDir(paths.DataDir) {
			purgeDir = paths.DataDir
		}
		scheduleWindowsDelete(target, purgeDir)
		return nil
	}

	if err := os.Remove(exePath); err != nil && !errors.Is(err, os.ErrNotExist) {
		return fmt.Errorf("remove binary %s: %w", exePath, err)
	}
	return nil
}
