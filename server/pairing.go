package main

import (
	"bytes"
	"errors"
	"fmt"
	"io"
	"net/url"
	"os"
	"strconv"
	"strings"

	"github.com/mdp/qrterminal/v3"
	"golang.org/x/term"
	"rsc.io/qr"
)

const (
	pairingScheme  = "focuscore"
	pairingHost    = "pair"
	pairingVersion = "1"
)

func primaryURLFromDiscovered(bind, localURL string, lanURLs []string) (baseURL string, hasLAN bool, err error) {
	if len(lanURLs) > 0 {
		return lanURLs[0], true, nil
	}
	if localURL != "" {
		return localURL, false, nil
	}
	return "", false, fmt.Errorf("cannot determine reachable URL from bind address %q", bind)
}

func selectPrimaryURL(bind string) (baseURL string, hasLAN bool, err error) {
	if _, _, err := parseBindAddress(bind); err != nil {
		return "", false, err
	}
	localURL, lanURLs := discoverURLs(bind)
	return primaryURLFromDiscovered(bind, localURL, lanURLs)
}

func buildPairingURI(baseURL, token string) (string, error) {
	baseURL = strings.TrimSpace(baseURL)
	token = strings.TrimSpace(token)
	if baseURL == "" {
		return "", errors.New("server URL cannot be empty")
	}
	parsed, err := url.Parse(baseURL)
	if err != nil {
		return "", fmt.Errorf("invalid server URL %q: %w", baseURL, err)
	}
	if (parsed.Scheme != "http" && parsed.Scheme != "https") || strings.TrimSpace(parsed.Host) == "" {
		return "", fmt.Errorf("server URL %q must start with http:// or https:// and include a host", baseURL)
	}
	if token == "" {
		return "", errors.New("auth token cannot be empty")
	}

	u := url.URL{
		Scheme: pairingScheme,
		Host:   pairingHost,
		RawQuery: "v=" + url.QueryEscape(pairingVersion) +
			"&url=" + url.QueryEscape(baseURL) +
			"&token=" + url.QueryEscape(token),
	}
	return u.String(), nil
}

func qrColumnWidth(payload string) (int, error) {
	code, err := qr.Encode(payload, qr.M)
	if err != nil {
		return 0, fmt.Errorf("encode pairing QR: %w", err)
	}
	return code.Size + qrterminal.QUIET_ZONE*2, nil
}

func renderPairingQR(w io.Writer, payload string) error {
	if strings.TrimSpace(payload) == "" {
		return errors.New("pairing payload cannot be empty")
	}
	if _, err := qr.Encode(payload, qr.M); err != nil {
		return fmt.Errorf("encode pairing QR: %w", err)
	}
	var buf bytes.Buffer
	qrterminal.GenerateWithConfig(payload, qrterminal.Config{
		Level:          qrterminal.M,
		Writer:         &buf,
		HalfBlocks:     true,
		BlackChar:      qrterminal.BLACK_BLACK,
		WhiteBlackChar: qrterminal.WHITE_BLACK,
		WhiteChar:      qrterminal.WHITE_WHITE,
		BlackWhiteChar: qrterminal.BLACK_WHITE,
		QuietZone:      qrterminal.QUIET_ZONE,
	})
	_, err := io.WriteString(w, buf.String())
	return err
}

func canDisplayQR(w io.Writer, payload string) (ok bool, reason string) {
	if strings.EqualFold(strings.TrimSpace(os.Getenv("TERM")), "dumb") {
		return false, "terminal does not support Unicode QR blocks (TERM=dumb)"
	}
	colsNeeded, err := qrColumnWidth(payload)
	if err != nil {
		return false, err.Error()
	}
	if f, isFile := w.(*os.File); isFile && term.IsTerminal(int(f.Fd())) {
		if width, _, err := term.GetSize(int(f.Fd())); err == nil && width > 0 && width < colsNeeded {
			return false, fmt.Sprintf("terminal width (%d cols) is smaller than QR code (%d cols)", width, colsNeeded)
		}
		return true, ""
	}
	if colsEnv := strings.TrimSpace(os.Getenv("COLUMNS")); colsEnv != "" {
		if width, err := strconv.Atoi(colsEnv); err == nil && width > 0 && width < colsNeeded {
			return false, fmt.Sprintf("terminal width (%d cols) is smaller than QR code (%d cols)", width, colsNeeded)
		}
	}
	return true, ""
}

type pairingDetails struct {
	Bind       string
	ServerURL  string
	Token      string
	PairingURI string
	IsLoopback bool
	HasLAN     bool
}

type pairingPrintOptions struct {
	ShowHeader   bool
	ShowDetails  bool
	ShowQR       bool
	CheckRunning bool
	Running      bool
	ShowPairTip  bool
}

func resolvePairingDetails(cfg RuntimeConfig) (pairingDetails, error) {
	token := strings.TrimSpace(cfg.Token)
	if token == "" {
		return pairingDetails{}, errors.New("no auth token configured; run 'fcs install' first")
	}
	if err := validateBindAndToken(cfg.Bind, token, false); err != nil {
		return pairingDetails{}, err
	}
	serverURL, hasLAN, err := selectPrimaryURL(cfg.Bind)
	if err != nil {
		return pairingDetails{}, err
	}
	pairingURI, err := buildPairingURI(serverURL, token)
	if err != nil {
		return pairingDetails{}, err
	}
	return pairingDetails{
		Bind:       cfg.Bind,
		ServerURL:  serverURL,
		Token:      token,
		PairingURI: pairingURI,
		IsLoopback: isLoopbackBind(cfg.Bind),
		HasLAN:     hasLAN,
	}, nil
}

func printPairingWarnings(w io.Writer, d pairingDetails, checkRunning, running bool) {
	if checkRunning && !running {
		fmt.Fprintln(w, "  Warning: FocusCore server is not running (start it with 'fcs start').")
	}
	if d.IsLoopback {
		fmt.Fprintf(w, "  Warning: server is bound to loopback (%s); this QR code only works on the same device.\n", d.Bind)
	} else if !d.HasLAN {
		fmt.Fprintf(w, "  Warning: no LAN URL detected; %s may not be reachable from a phone.\n", d.ServerURL)
	}
}

func printPairingSection(w io.Writer, d pairingDetails, opts pairingPrintOptions) error {
	if opts.ShowHeader {
		fmt.Fprintln(w, "FocusCore mobile pairing:")
	} else {
		fmt.Fprintln(w, "Scan to connect:")
	}
	if opts.ShowDetails {
		fmt.Fprintf(w, "  Server URL:   %s\n", d.ServerURL)
		fmt.Fprintf(w, "  Auth token:   %s\n", d.Token)
	}
	fmt.Fprintf(w, "  Pairing URI:  %s\n", d.PairingURI)
	printPairingWarnings(w, d, opts.CheckRunning, opts.Running)

	if opts.ShowQR {
		if ok, reason := canDisplayQR(w, d.PairingURI); ok {
			fmt.Fprintln(w, "")
			fmt.Fprintln(w, "Scan this QR code in FocusCore (Android -> Settings -> Cross-device sync -> Scan QR code):")
			if err := renderPairingQR(w, d.PairingURI); err != nil {
				return err
			}
		} else {
			fmt.Fprintln(w, "")
			fmt.Fprintf(w, "  QR code omitted: %s.\n", reason)
			fmt.Fprintln(w, "  Use the Pairing URI above, or enter the Server URL and Auth token manually.")
		}
	}
	if opts.ShowPairTip {
		fmt.Fprintln(w, "  Run 'fcs pair' anytime to show this QR code again.")
	}
	return nil
}
