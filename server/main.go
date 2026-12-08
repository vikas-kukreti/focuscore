package main

import (
	"errors"
	"flag"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"time"
)

// version is set at build time via -ldflags "-X main.version=...".
var version = "dev"

func main() {
	cleanupLeftoverUpdateArtifacts()
	os.Exit(runCLI(os.Args[1:], os.Stdout, os.Stderr))
}

func runCLI(args []string, stdout, stderr io.Writer) int {
	if len(args) == 0 {
		printUsage(stdout)
		return 0
	}

	cmd := args[0]
	rest := args[1:]

	switch cmd {
	case "help", "--help", "-h":
		printUsage(stdout)
		return 0
	case "version", "--version", "-v":
		fmt.Fprintf(stdout, "fcs %s (%s/%s)\n", version, runtime.GOOS, runtime.GOARCH)
		return 0
	case "serve":
		if err := cmdServe(rest); err != nil {
			fmt.Fprintf(stderr, "error: %v\n", err)
			return 1
		}
		return 0
	case "start":
		if err := cmdStart(rest, stdout); err != nil {
			fmt.Fprintf(stderr, "error: %v\n", err)
			return 1
		}
		return 0
	case "stop":
		if err := cmdStop(rest, stdout); err != nil {
			fmt.Fprintf(stderr, "error: %v\n", err)
			return 1
		}
		return 0
	case "restart":
		if err := cmdRestart(rest, stdout); err != nil {
			fmt.Fprintf(stderr, "error: %v\n", err)
			return 1
		}
		return 0
	case "status":
		if err := cmdStatus(rest, stdout); err != nil {
			fmt.Fprintf(stderr, "error: %v\n", err)
			return 1
		}
		return 0
	case "autostart":
		if err := cmdAutostart(rest, stdout, stderr); err != nil {
			fmt.Fprintf(stderr, "error: %v\n", err)
			return 1
		}
		return 0
	case "install":
		if err := cmdInstall(rest, stdout, stderr); err != nil {
			fmt.Fprintf(stderr, "error: %v\n", err)
			return 1
		}
		return 0
	case "pair":
		if err := cmdPair(rest, stdout); err != nil {
			fmt.Fprintf(stderr, "error: %v\n", err)
			return 1
		}
		return 0
	case "update":
		if err := cmdUpdate(rest, stdout); err != nil {
			fmt.Fprintf(stderr, "error: %v\n", err)
			return 1
		}
		return 0
	case "uninstall":
		if err := cmdUninstall(rest, stdout); err != nil {
			fmt.Fprintf(stderr, "error: %v\n", err)
			return 1
		}
		return 0
	default:
		fmt.Fprintf(stderr, "unknown command: %s\n\n", cmd)
		printUsage(stderr)
		return 2
	}
}

func printUsage(w io.Writer) {
	fmt.Fprint(w, `fcs — FocusCore sync server CLI

Usage:
  fcs <command> [flags]

Commands:
  install      Initialize config/data, enable autostart, and start the server
  pair         Show QR code and pairing details to connect a phone
  start        Start the sync server in the background (or --foreground)
  stop         Stop the background sync server
  restart      Restart the background sync server
  status       Show server state, URLs, token, paths, autostart, and version
  serve        Run the HTTP sync server in the foreground
  autostart    Manage login autostart: [on|off|status] (defaults to on)
  update       Download, verify, and apply the latest GitHub release
  uninstall    Stop server, remove autostart and binary (--purge deletes data)
  version      Print version information
  help         Show this help message

Flags:
  install:
    --yes, -y        Run non-interactively
    --no-autostart   Do not configure login autostart
    --bind <addr>    Bind address (default 0.0.0.0:5123, or random free port if busy)
    --token <token>  Bearer auth token (auto-generated if omitted)
    --db <path>      Database file path override

  pair:
    --no-qr          Print pairing URI, URL, and token without the QR graphic

  start:
    --foreground, -f Run in the foreground instead of detaching
    --bind <addr>    Temporary bind address override
    --db <path>      Temporary database path override
    --token <token>  Temporary Bearer token override

  update:
    --check          Check whether a newer release exists without installing
    --force          Reinstall even if already on the latest version
    --version <tag>  Install a specific release tag (e.g. v0.3.10)

  uninstall:
    --purge          Also remove config, database, and log files
    --yes, -y        Run non-interactively

Environment overrides:
  FOCUSCORE_ADDR     Override configured bind address
  FOCUSCORE_DB       Override configured SQLite database path
  SYNC_AUTH_TOKEN    Override configured Bearer auth token
`)
}

func newSubFlagSet(name string) *flag.FlagSet {
	fs := flag.NewFlagSet(name, flag.ContinueOnError)
	fs.SetOutput(io.Discard)
	return fs
}

func parseSubFlags(fs *flag.FlagSet, args []string) (helpRequested bool, err error) {
	if err := fs.Parse(args); err != nil {
		if errors.Is(err, flag.ErrHelp) {
			return true, nil
		}
		return false, err
	}
	if fs.NArg() > 0 {
		return false, fmt.Errorf("unexpected argument %q", fs.Arg(0))
	}
	return false, nil
}

func resolveSelfExecutable() (string, error) {
	exe, err := os.Executable()
	if err != nil {
		return "", fmt.Errorf("locate current executable: %w", err)
	}
	if abs, err := filepath.Abs(exe); err == nil {
		exe = abs
	}
	return exe, nil
}

func cmdServe(args []string) error {
	fs := newSubFlagSet("serve")
	var bindFlag, dbFlag, tokenFlag string
	fs.StringVar(&bindFlag, "bind", "", "bind address")
	fs.StringVar(&dbFlag, "db", "", "database path")
	fs.StringVar(&tokenFlag, "token", "", "auth token")
	helpReq, err := parseSubFlags(fs, args)
	if err != nil {
		return err
	}
	if helpReq {
		printUsage(os.Stdout)
		return nil
	}

	paths, err := resolvePaths()
	if err != nil {
		return err
	}
	cfg, err := resolveEffectiveConfig(paths, true)
	if err != nil {
		return err
	}
	if bindFlag != "" {
		cfg.Bind = bindFlag
	}
	if dbFlag != "" {
		cfg.DBPath = dbFlag
	}
	if tokenFlag != "" {
		cfg.Token = tokenFlag
	}
	return runServe(paths, cfg)
}

func cmdStart(args []string, stdout io.Writer) error {
	fs := newSubFlagSet("start")
	var foreground, foregroundShort bool
	var bindFlag, dbFlag, tokenFlag string
	fs.BoolVar(&foreground, "foreground", false, "run in foreground")
	fs.BoolVar(&foregroundShort, "f", false, "run in foreground")
	fs.StringVar(&bindFlag, "bind", "", "bind address")
	fs.StringVar(&dbFlag, "db", "", "database path")
	fs.StringVar(&tokenFlag, "token", "", "auth token")
	helpReq, err := parseSubFlags(fs, args)
	if err != nil {
		return err
	}
	if helpReq {
		printUsage(stdout)
		return nil
	}

	paths, err := resolvePaths()
	if err != nil {
		return err
	}
	cfg, err := resolveEffectiveConfig(paths, true)
	if err != nil {
		return err
	}
	if bindFlag != "" {
		cfg.Bind = bindFlag
		_ = os.Setenv("FOCUSCORE_ADDR", bindFlag)
	}
	if dbFlag != "" {
		cfg.DBPath = dbFlag
		_ = os.Setenv("FOCUSCORE_DB", dbFlag)
	}
	if tokenFlag != "" {
		cfg.Token = tokenFlag
		_ = os.Setenv("SYNC_AUTH_TOKEN", tokenFlag)
	}

	if foreground || foregroundShort {
		return runServe(paths, cfg)
	}

	if running, pid, _ := inspectServerStatus(paths); running {
		fmt.Fprintf(stdout, "FocusCore server is already running (PID %d).\n", pid)
		return nil
	}

	pid, err := startBackground(paths, cfg)
	if err != nil {
		return err
	}

	localURL, lanURLs := discoverURLs(cfg.Bind)
	fmt.Fprintf(stdout, "FocusCore server started (PID %d).\n", pid)
	fmt.Fprintf(stdout, "  Bind:   %s\n", cfg.Bind)
	if localURL != "" {
		fmt.Fprintf(stdout, "  Local:  %s\n", localURL)
	}
	for _, u := range lanURLs {
		fmt.Fprintf(stdout, "  LAN:    %s\n", u)
	}
	fmt.Fprintf(stdout, "  Log:    %s\n", paths.LogFile)
	return nil
}

func cmdStop(args []string, stdout io.Writer) error {
	fs := newSubFlagSet("stop")
	helpReq, err := parseSubFlags(fs, args)
	if err != nil {
		return err
	}
	if helpReq {
		printUsage(stdout)
		return nil
	}

	paths, err := resolvePaths()
	if err != nil {
		return err
	}
	running, pid, staleCleaned := inspectServerStatus(paths)
	if !running {
		if staleCleaned {
			fmt.Fprintln(stdout, "FocusCore server is not running (cleaned stale PID file).")
		} else {
			fmt.Fprintln(stdout, "FocusCore server is not running.")
		}
		return nil
	}
	if err := stopProcess(paths, pid); err != nil {
		return err
	}
	fmt.Fprintf(stdout, "FocusCore server stopped (PID %d).\n", pid)
	return nil
}

func cmdRestart(args []string, stdout io.Writer) error {
	fs := newSubFlagSet("restart")
	helpReq, err := parseSubFlags(fs, args)
	if err != nil {
		return err
	}
	if helpReq {
		printUsage(stdout)
		return nil
	}

	paths, err := resolvePaths()
	if err != nil {
		return err
	}
	if running, pid, _ := inspectServerStatus(paths); running {
		if err := stopProcess(paths, pid); err != nil {
			return fmt.Errorf("stop existing server: %w", err)
		}
		fmt.Fprintf(stdout, "FocusCore server stopped (PID %d).\n", pid)
	}

	cfg, err := resolveEffectiveConfig(paths, true)
	if err != nil {
		return err
	}
	pid, err := startBackground(paths, cfg)
	if err != nil {
		return err
	}
	fmt.Fprintf(stdout, "FocusCore server started (PID %d).\n", pid)
	return nil
}

func cmdStatus(args []string, stdout io.Writer) error {
	fs := newSubFlagSet("status")
	helpReq, err := parseSubFlags(fs, args)
	if err != nil {
		return err
	}
	if helpReq {
		printUsage(stdout)
		return nil
	}

	paths, err := resolvePaths()
	if err != nil {
		return err
	}
	running, pid, staleCleaned := inspectServerStatus(paths)
	cfg, cfgErr := resolveEffectiveConfig(paths, false)

	_, autoDetail, autoErr := autostartStatus(paths)
	if autoErr != nil {
		autoDetail = fmt.Sprintf("unknown (%v)", autoErr)
	}

	if running {
		if cfgErr == nil {
			if err := probeHealth(cfg.Bind, 500*time.Millisecond); err == nil {
				fmt.Fprintf(stdout, "Status:      running (PID %d, healthy)\n", pid)
			} else {
				fmt.Fprintf(stdout, "Status:      running (PID %d, health check failed: %v)\n", pid, err)
			}
		} else {
			fmt.Fprintf(stdout, "Status:      running (PID %d)\n", pid)
		}
	} else if staleCleaned {
		fmt.Fprintln(stdout, "Status:      stopped (cleaned stale PID file)")
	} else {
		fmt.Fprintln(stdout, "Status:      stopped")
	}

	fmt.Fprintf(stdout, "Version:     %s\n", version)
	if cfgErr != nil {
		fmt.Fprintf(stdout, "Config:      error reading %s (%v)\n", paths.ConfigFile, cfgErr)
		fmt.Fprintf(stdout, "Data path:   %s\n", paths.DataDir)
		fmt.Fprintf(stdout, "Log path:    %s\n", paths.LogFile)
		fmt.Fprintf(stdout, "Autostart:   %s\n", autoDetail)
		return nil
	}

	fmt.Fprintf(stdout, "Bind:        %s\n", cfg.Bind)
	localURL, lanURLs := discoverURLs(cfg.Bind)
	if localURL != "" {
		fmt.Fprintf(stdout, "Local URL:   %s\n", localURL)
	}
	if len(lanURLs) > 0 {
		fmt.Fprintf(stdout, "LAN URL(s):  %s\n", strings.Join(lanURLs, ", "))
	} else if isLoopbackBind(cfg.Bind) {
		fmt.Fprintln(stdout, "LAN URL(s):  none (bound to loopback)")
	} else {
		fmt.Fprintln(stdout, "LAN URL(s):  none detected")
	}

	if cfg.Token != "" {
		fmt.Fprintf(stdout, "Auth token:  %s\n", cfg.Token)
	} else {
		fmt.Fprintln(stdout, "Auth token:  (not configured — run 'fcs install')")
	}

	if cfg.ConfigExists {
		fmt.Fprintf(stdout, "Config path: %s\n", paths.ConfigFile)
	} else {
		fmt.Fprintf(stdout, "Config path: %s (not created yet)\n", paths.ConfigFile)
	}
	fmt.Fprintf(stdout, "Data path:   %s (db: %s)\n", paths.DataDir, cfg.DBPath)
	fmt.Fprintf(stdout, "Log path:    %s\n", paths.LogFile)
	fmt.Fprintf(stdout, "Autostart:   %s\n", autoDetail)
	fmt.Fprintln(stdout, "Pair a phone: fcs pair")
	return nil
}

func cmdPair(args []string, stdout io.Writer) error {
	fs := newSubFlagSet("pair")
	var noQR bool
	fs.BoolVar(&noQR, "no-qr", false, "suppress QR graphic")
	helpReq, err := parseSubFlags(fs, args)
	if err != nil {
		return err
	}
	if helpReq {
		printUsage(stdout)
		return nil
	}

	paths, err := resolvePaths()
	if err != nil {
		return err
	}
	cfg, err := resolveEffectiveConfig(paths, false)
	if err != nil {
		return err
	}
	details, err := resolvePairingDetails(cfg)
	if err != nil {
		return err
	}
	running, _, _ := inspectServerStatus(paths)
	return printPairingSection(stdout, details, pairingPrintOptions{
		ShowHeader:   true,
		ShowDetails:  true,
		ShowQR:       !noQR,
		CheckRunning: true,
		Running:      running,
	})
}

func cmdAutostart(args []string, stdout, stderr io.Writer) error {
	action := "on"
	if len(args) > 0 {
		if args[0] == "--help" || args[0] == "-h" {
			fmt.Fprintln(stdout, "Usage: fcs autostart [on|off|status]")
			return nil
		}
		if len(args) > 1 {
			fmt.Fprintln(stderr, "Usage: fcs autostart [on|off|status]")
			return fmt.Errorf("unexpected argument %q", args[1])
		}
		action = strings.ToLower(strings.TrimSpace(args[0]))
	}

	paths, err := resolvePaths()
	if err != nil {
		return err
	}

	switch action {
	case "on", "enable":
		exePath, err := resolveSelfExecutable()
		if err != nil {
			return err
		}
		target, err := enableAutostart(exePath, paths)
		if err != nil {
			return err
		}
		fmt.Fprintf(stdout, "Autostart enabled (%s).\n", target)
		if runtime.GOOS == "linux" {
			fmt.Fprintln(stdout, "Tip: on headless servers, run 'loginctl enable-linger \"$USER\"' so user services start before SSH login.")
		}
		return nil

	case "off", "disable":
		removed, err := disableAutostart(paths)
		if err != nil {
			return err
		}
		if removed {
			fmt.Fprintln(stdout, "Autostart disabled.")
		} else {
			fmt.Fprintln(stdout, "Autostart is already disabled.")
		}
		return nil

	case "status":
		_, detail, err := autostartStatus(paths)
		if err != nil {
			return err
		}
		fmt.Fprintf(stdout, "Autostart: %s\n", detail)
		return nil

	default:
		fmt.Fprintln(stderr, "Usage: fcs autostart [on|off|status]")
		return fmt.Errorf("unknown autostart action %q", args[0])
	}
}

func cmdInstall(args []string, stdout, stderr io.Writer) error {
	fs := newSubFlagSet("install")
	var yes, yesShort, noAutostart bool
	var bindFlag, tokenFlag, dbFlag string
	fs.BoolVar(&yes, "yes", false, "accept defaults without prompting")
	fs.BoolVar(&yesShort, "y", false, "accept defaults without prompting")
	fs.BoolVar(&noAutostart, "no-autostart", false, "do not enable login autostart")
	fs.StringVar(&bindFlag, "bind", "", "bind address")
	fs.StringVar(&tokenFlag, "token", "", "auth token")
	fs.StringVar(&dbFlag, "db", "", "database path")
	helpReq, err := parseSubFlags(fs, args)
	if err != nil {
		return err
	}
	if helpReq {
		printUsage(stdout)
		return nil
	}
	_ = yes || yesShort

	paths, err := resolvePaths()
	if err != nil {
		return err
	}
	if err := ensureAppDirs(paths); err != nil {
		return err
	}

	cfg, exists, err := loadConfigFile(paths.ConfigFile)
	if err != nil {
		return err
	}
	if !exists {
		cfg = Config{
			DBPath: paths.DBFile,
		}
	}
	if bindFlag != "" {
		cfg.Bind = bindFlag
	} else if strings.TrimSpace(cfg.Bind) == "" {
		chosen, err := chooseDefaultBind()
		if err != nil {
			if strings.TrimSpace(os.Getenv("FOCUSCORE_ADDR")) == "" {
				return err
			}
			cfg.Bind = defaultBind
		} else {
			cfg.Bind = chosen
		}
	}
	if dbFlag != "" {
		cfg.DBPath = dbFlag
	} else if strings.TrimSpace(cfg.DBPath) == "" {
		cfg.DBPath = paths.DBFile
	}
	if tokenFlag != "" {
		cfg.Token = tokenFlag
	} else if strings.TrimSpace(cfg.Token) == "" {
		tok, err := generateToken()
		if err != nil {
			return err
		}
		cfg.Token = tok
	}

	if err := validateBindAndToken(cfg.Bind, cfg.Token, false); err != nil {
		return err
	}
	if err := saveConfigFile(paths, cfg); err != nil {
		return err
	}

	autostartState := "skipped (--no-autostart)"
	if !noAutostart {
		exePath, err := resolveSelfExecutable()
		if err != nil {
			return err
		}
		target, err := enableAutostart(exePath, paths)
		if err != nil {
			fmt.Fprintf(stderr, "Warning: could not enable autostart: %v\n", err)
			autostartState = "unavailable (manual 'fcs start' required)"
		} else {
			autostartState = fmt.Sprintf("enabled (%s)", target)
		}
	}

	// Restart if already running so any updated bind/token/db takes effect.
	if running, pid, _ := inspectServerStatus(paths); running {
		if err := stopProcess(paths, pid); err != nil {
			return fmt.Errorf("stop existing server: %w", err)
		}
	}

	effCfg, err := resolveEffectiveConfig(paths, false)
	if err != nil {
		return err
	}
	pid, err := startBackground(paths, effCfg)
	if err != nil {
		return err
	}

	localURL, lanURLs := discoverURLs(effCfg.Bind)

	fmt.Fprintln(stdout, "")
	fmt.Fprintln(stdout, "FocusCore sync server installed and running.")
	fmt.Fprintf(stdout, "  PID:         %d\n", pid)
	fmt.Fprintf(stdout, "  Bind:        %s\n", effCfg.Bind)
	if localURL != "" {
		fmt.Fprintf(stdout, "  Local URL:   %s\n", localURL)
	}
	if len(lanURLs) > 0 {
		fmt.Fprintf(stdout, "  LAN URL(s):  %s\n", strings.Join(lanURLs, ", "))
	}
	fmt.Fprintf(stdout, "  Auth token:  %s\n", effCfg.Token)
	fmt.Fprintf(stdout, "  Config:      %s\n", paths.ConfigFile)
	fmt.Fprintf(stdout, "  Database:    %s\n", effCfg.DBPath)
	fmt.Fprintf(stdout, "  Log:         %s\n", paths.LogFile)
	fmt.Fprintf(stdout, "  Autostart:   %s\n", autostartState)
	fmt.Fprintln(stdout, "")
	fmt.Fprintln(stdout, "Next steps:")
	fmt.Fprintln(stdout, "  1. Open FocusCore on Android, macOS, or Windows -> Settings -> Cross-device sync.")
	if len(lanURLs) > 0 {
		fmt.Fprintf(stdout, "  2. Scan the QR code below on Android, or enter Server URL (e.g. %s) and the Auth token above.\n", lanURLs[0])
	} else if localURL != "" {
		fmt.Fprintf(stdout, "  2. Scan the QR code below on Android, or enter Server URL (%s) and the Auth token above.\n", localURL)
	}
	fmt.Fprintln(stdout, "  3. Manage the server with: fcs status | fcs pair | fcs stop | fcs restart | fcs update | fcs uninstall")
	if !isLoopbackBind(effCfg.Bind) {
		_, port, _ := parseBindAddress(effCfg.Bind)
		if port == "" {
			port = "5123"
		}
		fmt.Fprintln(stdout, "")
		fmt.Fprintln(stdout, "Security note: the server listens on your network over HTTP. Keep your auth token")
		fmt.Fprintf(stdout, "private and use Tailscale or an HTTPS reverse proxy instead of exposing port %s\n", port)
		fmt.Fprintln(stdout, "directly to the public internet.")
	}

	details, err := resolvePairingDetails(effCfg)
	if err != nil {
		return err
	}
	fmt.Fprintln(stdout, "")
	return printPairingSection(stdout, details, pairingPrintOptions{
		ShowHeader:  false,
		ShowDetails: false,
		ShowQR:      true,
		ShowPairTip: true,
	})
}

func cmdUpdate(args []string, stdout io.Writer) error {
	fs := newSubFlagSet("update")
	var checkOnly, force bool
	var targetTag string
	fs.BoolVar(&checkOnly, "check", false, "check for updates without installing")
	fs.BoolVar(&force, "force", false, "reinstall even if up to date")
	fs.StringVar(&targetTag, "version", "", "specific release tag")
	helpReq, err := parseSubFlags(fs, args)
	if err != nil {
		return err
	}
	if helpReq {
		printUsage(stdout)
		return nil
	}

	paths, err := resolvePaths()
	if err != nil {
		return err
	}

	tag, changed, err := performUpdate(paths, updateOptions{
		CheckOnly: checkOnly,
		Force:     force,
		TargetTag: targetTag,
	})
	if err != nil {
		return err
	}
	if !changed {
		fmt.Fprintf(stdout, "fcs is already up to date (%s).\n", tag)
		return nil
	}
	if checkOnly {
		fmt.Fprintf(stdout, "Update available: %s -> %s\n", version, tag)
		return nil
	}
	fmt.Fprintf(stdout, "Updated fcs to %s.\n", tag)
	return nil
}

func cmdUninstall(args []string, stdout io.Writer) error {
	fs := newSubFlagSet("uninstall")
	var purge, yes, yesShort bool
	fs.BoolVar(&purge, "purge", false, "also remove config, database, and logs")
	fs.BoolVar(&yes, "yes", false, "run non-interactively")
	fs.BoolVar(&yesShort, "y", false, "run non-interactively")
	helpReq, err := parseSubFlags(fs, args)
	if err != nil {
		return err
	}
	if helpReq {
		printUsage(stdout)
		return nil
	}
	_ = yes || yesShort

	paths, err := resolvePaths()
	if err != nil {
		return err
	}
	exePath, err := resolveSelfExecutable()
	if err != nil {
		return err
	}

	if err := performUninstall(paths, exePath, purge); err != nil {
		return err
	}

	fmt.Fprintln(stdout, "FocusCore server uninstalled (service stopped, autostart and binary removed).")
	if purge {
		fmt.Fprintln(stdout, "Configuration, database, and logs purged.")
	} else {
		fmt.Fprintf(stdout, "Configuration and database preserved:\n  Config: %s\n  Data:   %s\n", paths.ConfigFile, paths.DataDir)
	}
	return nil
}
