package main

import (
	"bytes"
	"net"
	"net/url"
	"os"
	"os/exec"
	"strconv"
	"strings"
	"testing"
)

func TestBuildPairingURI(t *testing.T) {
	uri, err := buildPairingURI("http://192.168.1.42:5123", "abc123+token=/xyz")
	if err != nil {
		t.Fatalf("buildPairingURI failed: %v", err)
	}
	if !strings.HasPrefix(uri, "focuscore://pair?v=1&url=") {
		t.Fatalf("unexpected pairing URI prefix: %q", uri)
	}

	parsed, err := url.Parse(uri)
	if err != nil {
		t.Fatalf("url.Parse pairing URI: %v", err)
	}
	if parsed.Scheme != "focuscore" || parsed.Host != "pair" {
		t.Fatalf("unexpected scheme/host: %s://%s", parsed.Scheme, parsed.Host)
	}
	q := parsed.Query()
	if q.Get("v") != "1" {
		t.Fatalf("v = %q, want 1", q.Get("v"))
	}
	if q.Get("url") != "http://192.168.1.42:5123" {
		t.Fatalf("url = %q, want http://192.168.1.42:5123", q.Get("url"))
	}
	if q.Get("token") != "abc123+token=/xyz" {
		t.Fatalf("token = %q, want abc123+token=/xyz", q.Get("token"))
	}

	httpsURI, err := buildPairingURI("https://focuscore.tail1234.ts.net", "0123456789abcdef")
	if err != nil {
		t.Fatalf("buildPairingURI https failed: %v", err)
	}
	parsedHTTPS, err := url.Parse(httpsURI)
	if err != nil {
		t.Fatalf("url.Parse https pairing URI: %v", err)
	}
	if parsedHTTPS.Query().Get("url") != "https://focuscore.tail1234.ts.net" {
		t.Fatalf("https url mismatch: %q", parsedHTTPS.Query().Get("url"))
	}

	for _, tc := range []struct {
		name    string
		baseURL string
		token   string
	}{
		{"empty url", "", "0123456789abcdef"},
		{"non-http scheme", "ftp://192.168.1.2:5123", "0123456789abcdef"},
		{"missing host", "http://", "0123456789abcdef"},
		{"empty token", "http://192.168.1.2:5123", ""},
	} {
		if _, err := buildPairingURI(tc.baseURL, tc.token); err == nil {
			t.Fatalf("%s: expected error, got nil", tc.name)
		}
	}
}

func TestPrimaryURLSelection(t *testing.T) {
	u, hasLAN, err := primaryURLFromDiscovered("0.0.0.0:5123", "http://127.0.0.1:5123", []string{"http://192.168.1.10:5123", "http://10.0.0.5:5123"})
	if err != nil || !hasLAN || u != "http://192.168.1.10:5123" {
		t.Fatalf("wildcard with LAN failed: u=%q hasLAN=%v err=%v", u, hasLAN, err)
	}

	u, hasLAN, err = primaryURLFromDiscovered("[::]:5123", "http://127.0.0.1:5123", []string{"http://192.168.1.10:5123"})
	if err != nil || !hasLAN || u != "http://192.168.1.10:5123" {
		t.Fatalf("ipv6 wildcard with LAN failed: u=%q hasLAN=%v err=%v", u, hasLAN, err)
	}

	u, hasLAN, err = primaryURLFromDiscovered("0.0.0.0:5123", "http://127.0.0.1:5123", nil)
	if err != nil || hasLAN || u != "http://127.0.0.1:5123" {
		t.Fatalf("wildcard without LAN failed: u=%q hasLAN=%v err=%v", u, hasLAN, err)
	}

	u, hasLAN, err = selectPrimaryURL("127.0.0.1:5123")
	if err != nil || hasLAN || u != "http://127.0.0.1:5123" {
		t.Fatalf("loopback failed: u=%q hasLAN=%v err=%v", u, hasLAN, err)
	}

	u, hasLAN, err = selectPrimaryURL("192.168.1.55:5123")
	if err != nil || !hasLAN || u != "http://192.168.1.55:5123" {
		t.Fatalf("explicit LAN failed: u=%q hasLAN=%v err=%v", u, hasLAN, err)
	}
}

func TestPrioritizeDefaultRouteIP(t *testing.T) {
	ips := []string{"172.17.0.1", "192.168.1.42", "10.0.0.9"}
	got := prioritizeIP(ips, "192.168.1.42")
	want := []string{"192.168.1.42", "172.17.0.1", "10.0.0.9"}
	if strings.Join(got, ",") != strings.Join(want, ",") {
		t.Fatalf("prioritizeIP = %v, want %v", got, want)
	}
	if got := prioritizeIP(ips, "203.0.113.7"); strings.Join(got, ",") != strings.Join(ips, ",") {
		t.Fatalf("unknown preferred IP should leave order unchanged, got %v", got)
	}
	if got := prioritizeIP(ips, ""); strings.Join(got, ",") != strings.Join(ips, ",") {
		t.Fatalf("empty preferred IP should leave order unchanged, got %v", got)
	}
}

func TestRenderPairingQRAndTerminalGuards(t *testing.T) {
	payload, err := buildPairingURI("http://192.168.1.42:5123", strings.Repeat("a", 64))
	if err != nil {
		t.Fatalf("buildPairingURI: %v", err)
	}

	cols, err := qrColumnWidth(payload)
	if err != nil {
		t.Fatalf("qrColumnWidth: %v", err)
	}
	if cols > 80 {
		t.Fatalf("QR width = %d cols, expected <= 80 to fit standard 80-120 col terminals", cols)
	}

	var buf bytes.Buffer
	if err := renderPairingQR(&buf, payload); err != nil {
		t.Fatalf("renderPairingQR: %v", err)
	}
	qrOut := buf.String()
	if !strings.ContainsAny(qrOut, "█▀▄") {
		t.Fatalf("expected Unicode half-block QR output, got:\n%s", qrOut)
	}

	t.Setenv("TERM", "xterm-256color")
	t.Setenv("COLUMNS", "")
	if ok, reason := canDisplayQR(&buf, payload); !ok {
		t.Fatalf("expected QR displayable in default terminal, got reason=%q", reason)
	}

	t.Setenv("TERM", "dumb")
	if ok, reason := canDisplayQR(&buf, payload); ok || !strings.Contains(reason, "TERM=dumb") {
		t.Fatalf("expected TERM=dumb rejection, got ok=%v reason=%q", ok, reason)
	}

	t.Setenv("TERM", "xterm-256color")
	t.Setenv("COLUMNS", "20")
	if ok, reason := canDisplayQR(&buf, payload); ok || !strings.Contains(reason, "smaller than QR code") {
		t.Fatalf("expected narrow terminal rejection, got ok=%v reason=%q", ok, reason)
	}
}

func TestDefaultPortSelectionAndPersistence(t *testing.T) {
	// 1. Probe reports 5123 free -> chooses 0.0.0.0:5123.
	chosen, err := chooseDefaultBindWithProbe(func(addr string) bool {
		return addr == "0.0.0.0:5123"
	})
	if err != nil || chosen != "0.0.0.0:5123" {
		t.Fatalf("expected 0.0.0.0:5123 when free, got %q (err=%v)", chosen, err)
	}

	// 2. Probe reports 5123 occupied -> chooses random port in 49152-65535.
	chosen, err = chooseDefaultBindWithProbe(func(addr string) bool {
		return addr != "0.0.0.0:5123"
	})
	if err != nil {
		t.Fatalf("fallback port selection failed: %v", err)
	}
	host, portStr, err := parseBindAddress(chosen)
	if err != nil {
		t.Fatalf("parse chosen bind %q: %v", chosen, err)
	}
	portNum, _ := strconv.Atoi(portStr)
	if host != "0.0.0.0" || portNum < 49152 || portNum > 65535 {
		t.Fatalf("expected 0.0.0.0 in [49152,65535], got %q", chosen)
	}

	// 3. Real socket check: occupy 0.0.0.0:5123 if available, verify fallback picks a real free port.
	ln5123, err5123 := net.Listen("tcp", "0.0.0.0:5123")
	if err5123 == nil {
		t.Cleanup(func() { _ = ln5123.Close() })
		realFallback, err := chooseDefaultBind()
		if err != nil {
			t.Fatalf("chooseDefaultBind with 5123 occupied: %v", err)
		}
		_, fbPortStr, err := parseBindAddress(realFallback)
		if err != nil {
			t.Fatalf("parse fallback %q: %v", realFallback, err)
		}
		fbPort, _ := strconv.Atoi(fbPortStr)
		if fbPort < 49152 || fbPort > 65535 || fbPort == 5123 {
			t.Fatalf("unexpected real fallback bind %q", realFallback)
		}
		// Ensure chooseDefaultBind did not leave the fallback listener open.
		lnCheck, err := net.Listen("tcp", realFallback)
		if err != nil {
			t.Fatalf("fallback port %q remained held after selection: %v", realFallback, err)
		}
		_ = lnCheck.Close()

		// Release 5123 and verify preferred port is chosen and not left held.
		_ = ln5123.Close()
		realPreferred, err := chooseDefaultBind()
		if err != nil || realPreferred != "0.0.0.0:5123" {
			t.Fatalf("expected 0.0.0.0:5123 after release, got %q (err=%v)", realPreferred, err)
		}
		lnCheck5123, err := net.Listen("tcp", "0.0.0.0:5123")
		if err != nil {
			t.Fatalf("preferred port 5123 remained held after selection: %v", err)
		}
		_ = lnCheck5123.Close()
	}

	// 4. First-run bootstrap persists port once; subsequent calls reuse it without rerandomizing.
	_ = isolateEnv(t)
	paths, err := resolvePaths()
	if err != nil {
		t.Fatalf("resolvePaths: %v", err)
	}

	// Hold 5123 if free so first-run bootstrap picks a non-5123 port and saves it.
	if hold, err := net.Listen("tcp", "0.0.0.0:5123"); err == nil {
		defer hold.Close()
		rc1, err := resolveEffectiveConfig(paths, true)
		if err != nil {
			t.Fatalf("first bootstrap failed: %v", err)
		}
		if rc1.Bind == "0.0.0.0:5123" || rc1.Bind == "0.0.0.0:8080" {
			t.Fatalf("expected fallback bind when 5123 occupied, got %q", rc1.Bind)
		}
		// Release 5123 and call resolveEffectiveConfig again: must keep saved port!
		_ = hold.Close()
		rc2, err := resolveEffectiveConfig(paths, true)
		if err != nil {
			t.Fatalf("second resolve failed: %v", err)
		}
		if rc2.Bind != rc1.Bind {
			t.Fatalf("saved port was rerandomized: first=%q second=%q", rc1.Bind, rc2.Bind)
		}

		// FOCUSCORE_ADDR must override saved port accurately.
		t.Setenv("FOCUSCORE_ADDR", "127.0.0.1:9123")
		rc3, err := resolveEffectiveConfig(paths, false)
		if err != nil || rc3.Bind != "127.0.0.1:9123" {
			t.Fatalf("FOCUSCORE_ADDR override failed: rc=%+v err=%v", rc3, err)
		}
	}

	// 5. Legacy config containing 0.0.0.0:8080 keeps working unchanged.
	_ = isolateEnv(t)
	legacyPaths, err := resolvePaths()
	if err != nil {
		t.Fatalf("resolvePaths legacy: %v", err)
	}
	if err := saveConfigFile(legacyPaths, Config{
		Bind:   "0.0.0.0:8080",
		Token:  "legacy-token-0123456789abcdef",
		DBPath: legacyPaths.DBFile,
	}); err != nil {
		t.Fatalf("save legacy config: %v", err)
	}
	legacyEff, err := resolveEffectiveConfig(legacyPaths, true)
	if err != nil || legacyEff.Bind != "0.0.0.0:8080" {
		t.Fatalf("legacy 8080 config should stay unchanged, got %+v (err=%v)", legacyEff, err)
	}
}

func TestExplicitBindOnInstallAndPairCLI(t *testing.T) {
	_ = isolateEnv(t)
	t.Setenv("TERM", "xterm-256color")
	t.Setenv("COLUMNS", "")

	// fcs pair without config/token fails and tells user to run fcs install.
	var out, errBuf bytes.Buffer
	if code := runCLI([]string{"pair"}, &out, &errBuf); code == 0 || !strings.Contains(errBuf.String(), "fcs install") {
		t.Fatalf("expected pair without token to fail mentioning 'fcs install', got code=%d err=%q", code, errBuf.String())
	}

	// Save config bound to loopback with server stopped -> fcs pair warns about stopped + loopback.
	paths, err := resolvePaths()
	if err != nil {
		t.Fatalf("resolvePaths: %v", err)
	}
	token := "0123456789abcdef0123456789abcdef"
	if err := saveConfigFile(paths, Config{
		Bind:   "127.0.0.1:5123",
		Token:  token,
		DBPath: paths.DBFile,
	}); err != nil {
		t.Fatalf("saveConfigFile: %v", err)
	}

	out.Reset()
	errBuf.Reset()
	if code := runCLI([]string{"pair"}, &out, &errBuf); code != 0 {
		t.Fatalf("fcs pair failed: code=%d err=%q", code, errBuf.String())
	}
	pairOut := out.String()
	for _, want := range []string{
		"FocusCore mobile pairing:",
		"http://127.0.0.1:5123",
		token,
		"focuscore://pair?v=1&url=",
		"not running",
		"loopback",
	} {
		if !strings.Contains(pairOut, want) {
			t.Fatalf("fcs pair output missing %q:\n%s", want, pairOut)
		}
	}
	if !strings.ContainsAny(pairOut, "█▀▄") {
		t.Fatalf("expected QR blocks in fcs pair output:\n%s", pairOut)
	}

	// fcs pair --no-qr suppresses QR graphics.
	out.Reset()
	errBuf.Reset()
	if code := runCLI([]string{"pair", "--no-qr"}, &out, &errBuf); code != 0 {
		t.Fatalf("fcs pair --no-qr failed: code=%d err=%q", code, errBuf.String())
	}
	if strings.ContainsAny(out.String(), "█▀▄") {
		t.Fatalf("fcs pair --no-qr should not print QR blocks:\n%s", out.String())
	}
	if !strings.Contains(out.String(), "focuscore://pair?v=1&url=") {
		t.Fatalf("fcs pair --no-qr missing pairing URI:\n%s", out.String())
	}

	// TERM=dumb prints pairing URI and clear note without broken blocks.
	t.Setenv("TERM", "dumb")
	out.Reset()
	errBuf.Reset()
	if code := runCLI([]string{"pair"}, &out, &errBuf); code != 0 {
		t.Fatalf("fcs pair TERM=dumb failed: code=%d err=%q", code, errBuf.String())
	}
	if strings.ContainsAny(out.String(), "█▀▄") {
		t.Fatalf("TERM=dumb should not output QR blocks:\n%s", out.String())
	}
	if !strings.Contains(out.String(), "focuscore://pair?v=1&url=") || !strings.Contains(out.String(), "TERM=dumb") {
		t.Fatalf("TERM=dumb missing URI or clear note:\n%s", out.String())
	}

	// Narrow COLUMNS prints pairing URI and clear note without broken blocks.
	t.Setenv("TERM", "xterm-256color")
	t.Setenv("COLUMNS", "24")
	out.Reset()
	errBuf.Reset()
	if code := runCLI([]string{"pair"}, &out, &errBuf); code != 0 {
		t.Fatalf("fcs pair narrow failed: code=%d err=%q", code, errBuf.String())
	}
	if strings.ContainsAny(out.String(), "█▀▄") {
		t.Fatalf("narrow terminal should not output QR blocks:\n%s", out.String())
	}
	if !strings.Contains(out.String(), "focuscore://pair?v=1&url=") || !strings.Contains(out.String(), "smaller than QR code") {
		t.Fatalf("narrow terminal missing URI or clear note:\n%s", out.String())
	}

	// Explicit LAN bind (with no-LAN vs LAN): ensure explicit non-loopback IP produces no loopback warning.
	t.Setenv("COLUMNS", "")
	if err := saveConfigFile(paths, Config{
		Bind:   "192.168.10.20:5123",
		Token:  token,
		DBPath: paths.DBFile,
	}); err != nil {
		t.Fatalf("saveConfigFile LAN: %v", err)
	}
	out.Reset()
	errBuf.Reset()
	if code := runCLI([]string{"pair", "--no-qr"}, &out, &errBuf); code != 0 {
		t.Fatalf("fcs pair LAN failed: code=%d err=%q", code, errBuf.String())
	}
	if strings.Contains(out.String(), "loopback") || !strings.Contains(out.String(), "http://192.168.10.20:5123") {
		t.Fatalf("unexpected LAN pair output:\n%s", out.String())
	}

	// No LAN URL on wildcard bind prints clear reachability warning.
	out.Reset()
	if err := printPairingSection(&out, pairingDetails{
		Bind:       "0.0.0.0:5123",
		ServerURL:  "http://127.0.0.1:5123",
		Token:      token,
		PairingURI: "focuscore://pair?v=1&url=http%3A%2F%2F127.0.0.1%3A5123&token=" + token,
		IsLoopback: false,
		HasLAN:     false,
	}, pairingPrintOptions{ShowHeader: true, ShowDetails: true, ShowQR: false}); err != nil {
		t.Fatalf("printPairingSection no-LAN failed: %v", err)
	}
	if !strings.Contains(out.String(), "no LAN URL detected") {
		t.Fatalf("expected no-LAN warning, got:\n%s", out.String())
	}

	// fcs status includes one-line pair hint and no QR blocks.
	out.Reset()
	errBuf.Reset()
	if code := runCLI([]string{"status"}, &out, &errBuf); code != 0 {
		t.Fatalf("fcs status failed: code=%d err=%q", code, errBuf.String())
	}
	if !strings.Contains(out.String(), "Pair a phone: fcs pair") || strings.ContainsAny(out.String(), "█▀▄") {
		t.Fatalf("unexpected status output:\n%s", out.String())
	}

	// fcs help documents pair and 5123 default.
	out.Reset()
	errBuf.Reset()
	if code := runCLI([]string{"help"}, &out, &errBuf); code != 0 {
		t.Fatalf("fcs help failed: code=%d err=%q", code, errBuf.String())
	}
	helpOut := out.String()
	for _, want := range []string{"pair", "--no-qr", "0.0.0.0:5123"} {
		if !strings.Contains(helpOut, want) {
			t.Fatalf("help output missing %q:\n%s", want, helpOut)
		}
	}

	// Explicit --bind on install is saved and honored exactly.
	_ = isolateEnv(t)
	exe := buildTestFCS(t, "v0.3.11-test")
	explicitAddr := freeLoopbackAddr(t)
	installOut, code := runSubcommand(t, exe, "install", "--yes", "--no-autostart", "--bind", explicitAddr)
	if code != 0 {
		t.Fatalf("install --bind failed (%d):\n%s", code, installOut)
	}
	t.Cleanup(func() {
		if _, err := os.Stat(exe); err == nil {
			_ = exec.Command(exe, "stop").Run()
		}
	})
	paths2, err := resolvePaths()
	if err != nil {
		t.Fatalf("resolvePaths2: %v", err)
	}
	saved, exists, err := loadConfigFile(paths2.ConfigFile)
	if err != nil || !exists || saved.Bind != explicitAddr {
		t.Fatalf("expected saved bind %q, got %+v (exists=%v, err=%v)", explicitAddr, saved, exists, err)
	}
	_, _ = runSubcommand(t, exe, "stop")
}
