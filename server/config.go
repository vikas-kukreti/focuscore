package main

import (
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"math/big"
	"net"
	"os"
	"path/filepath"
	"runtime"
	"sort"
	"strconv"
	"strings"
)

const (
	defaultHost          = "0.0.0.0"
	preferredDefaultPort = 5123
	defaultBind          = "0.0.0.0:5123"
	ephemeralPortMin     = 49152
	ephemeralPortMax     = 65535
	defaultDBName        = "focuscore.db"
	defaultConfig        = "server.json"
	defaultPIDName       = "fcs.pid"
	defaultLogName       = "server.log"
	tokenByteLength      = 32
)

// Paths holds OS-conventional locations for FocusCore server state.
type Paths struct {
	ConfigDir  string
	ConfigFile string
	DataDir    string
	DBFile     string
	PIDFile    string
	LogDir     string
	LogFile    string
}

// Config is the persisted JSON configuration in server.json.
type Config struct {
	Bind   string `json:"bind"`
	Token  string `json:"token"`
	DBPath string `json:"db_path"`
}

// RuntimeConfig represents the effective settings after merging defaults,
// server.json, and environment variable overrides.
type RuntimeConfig struct {
	Bind         string
	Token        string
	DBPath       string
	ConfigExists bool
}

func xdgDir(envKey, fallback string) string {
	if v := strings.TrimSpace(os.Getenv(envKey)); v != "" && filepath.IsAbs(v) {
		return v
	}
	return fallback
}

func resolvePaths() (Paths, error) {
	return resolvePathsForOS(runtime.GOOS)
}

func resolvePathsForOS(goos string) (Paths, error) {
	switch goos {
	case "windows":
		localAppData := strings.TrimSpace(os.Getenv("LOCALAPPDATA"))
		if localAppData == "" {
			home, err := os.UserHomeDir()
			if err != nil {
				return Paths{}, fmt.Errorf("resolve home directory: %w", err)
			}
			localAppData = filepath.Join(home, "AppData", "Local")
		}
		base := filepath.Join(localAppData, "FocusCore")
		return Paths{
			ConfigDir:  base,
			ConfigFile: filepath.Join(base, defaultConfig),
			DataDir:    base,
			DBFile:     filepath.Join(base, defaultDBName),
			PIDFile:    filepath.Join(base, defaultPIDName),
			LogDir:     base,
			LogFile:    filepath.Join(base, defaultLogName),
		}, nil

	case "darwin":
		home, err := os.UserHomeDir()
		if err != nil {
			return Paths{}, fmt.Errorf("resolve home directory: %w", err)
		}
		appSupport := filepath.Join(home, "Library", "Application Support", "FocusCore")
		logDir := filepath.Join(home, "Library", "Logs", "FocusCore")
		return Paths{
			ConfigDir:  appSupport,
			ConfigFile: filepath.Join(appSupport, defaultConfig),
			DataDir:    appSupport,
			DBFile:     filepath.Join(appSupport, defaultDBName),
			PIDFile:    filepath.Join(appSupport, defaultPIDName),
			LogDir:     logDir,
			LogFile:    filepath.Join(logDir, defaultLogName),
		}, nil

	default:
		home, err := os.UserHomeDir()
		if err != nil {
			return Paths{}, fmt.Errorf("resolve home directory: %w", err)
		}
		cfgRoot := xdgDir("XDG_CONFIG_HOME", filepath.Join(home, ".config"))
		dataRoot := xdgDir("XDG_DATA_HOME", filepath.Join(home, ".local", "share"))
		stateRoot := xdgDir("XDG_STATE_HOME", filepath.Join(home, ".local", "state"))

		cfgDir := filepath.Join(cfgRoot, "focuscore")
		dataDir := filepath.Join(dataRoot, "focuscore")
		logDir := filepath.Join(stateRoot, "focuscore")
		return Paths{
			ConfigDir:  cfgDir,
			ConfigFile: filepath.Join(cfgDir, defaultConfig),
			DataDir:    dataDir,
			DBFile:     filepath.Join(dataDir, defaultDBName),
			PIDFile:    filepath.Join(dataDir, defaultPIDName),
			LogDir:     logDir,
			LogFile:    filepath.Join(logDir, defaultLogName),
		}, nil
	}
}

func ensurePrivateDir(dir string) error {
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	if runtime.GOOS != "windows" {
		if err := os.Chmod(dir, 0o700); err != nil {
			return err
		}
	}
	return nil
}

func ensureAppDirs(paths Paths) error {
	for _, dir := range []string{paths.ConfigDir, paths.DataDir, paths.LogDir} {
		if err := ensurePrivateDir(dir); err != nil {
			return fmt.Errorf("create directory %s: %w", dir, err)
		}
	}
	return nil
}

func canListenTCP(addr string) bool {
	ln, err := net.Listen("tcp", addr)
	if err != nil {
		return false
	}
	_ = ln.Close()
	return true
}

func chooseDefaultBind() (string, error) {
	return chooseDefaultBindWithProbe(canListenTCP)
}

func chooseDefaultBindWithProbe(probe func(addr string) bool) (string, error) {
	preferred := net.JoinHostPort(defaultHost, strconv.Itoa(preferredDefaultPort))
	if probe(preferred) {
		return preferred, nil
	}

	span := big.NewInt(int64(ephemeralPortMax - ephemeralPortMin + 1))
	const maxAttempts = 128
	for i := 0; i < maxAttempts; i++ {
		n, err := rand.Int(rand.Reader, span)
		if err != nil {
			return "", fmt.Errorf("choose random port: %w", err)
		}
		port := ephemeralPortMin + int(n.Int64())
		candidate := net.JoinHostPort(defaultHost, strconv.Itoa(port))
		if probe(candidate) {
			return candidate, nil
		}
	}
	return "", fmt.Errorf("could not find an available TCP port in range %d-%d", ephemeralPortMin, ephemeralPortMax)
}

func generateToken() (string, error) {
	buf := make([]byte, tokenByteLength)
	if _, err := rand.Read(buf); err != nil {
		return "", fmt.Errorf("generate random token: %w", err)
	}
	return hex.EncodeToString(buf), nil
}

func loadConfigFile(path string) (Config, bool, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		if errors.Is(err, os.ErrNotExist) {
			return Config{}, false, nil
		}
		return Config{}, false, fmt.Errorf("read config %s: %w", path, err)
	}
	var cfg Config
	if err := json.Unmarshal(data, &cfg); err != nil {
		return Config{}, true, fmt.Errorf("parse config %s: %w", path, err)
	}
	return cfg, true, nil
}

func writeFileAtomic(path string, data []byte, perm os.FileMode) error {
	dir := filepath.Dir(path)
	tmp, err := os.CreateTemp(dir, ".tmp-*")
	if err != nil {
		return err
	}
	tmpName := tmp.Name()
	cleanup := true
	defer func() {
		if cleanup {
			_ = os.Remove(tmpName)
		}
	}()

	if runtime.GOOS != "windows" {
		if err := tmp.Chmod(perm); err != nil {
			_ = tmp.Close()
			return err
		}
	}
	if _, err := tmp.Write(data); err != nil {
		_ = tmp.Close()
		return err
	}
	if err := tmp.Sync(); err != nil {
		_ = tmp.Close()
		return err
	}
	if err := tmp.Close(); err != nil {
		return err
	}
	if err := os.Rename(tmpName, path); err != nil {
		return err
	}
	cleanup = false
	if runtime.GOOS != "windows" {
		if err := os.Chmod(path, perm); err != nil {
			return err
		}
	}
	return nil
}

func saveConfigFile(paths Paths, cfg Config) error {
	if err := ensureAppDirs(paths); err != nil {
		return err
	}
	if strings.TrimSpace(cfg.Bind) == "" {
		cfg.Bind = defaultBind
	}
	if strings.TrimSpace(cfg.DBPath) == "" {
		cfg.DBPath = paths.DBFile
	}
	payload, err := json.MarshalIndent(cfg, "", "  ")
	if err != nil {
		return fmt.Errorf("marshal config: %w", err)
	}
	payload = append(payload, '\n')
	if err := writeFileAtomic(paths.ConfigFile, payload, 0o600); err != nil {
		return fmt.Errorf("write config %s: %w", paths.ConfigFile, err)
	}
	return nil
}

func resolveEffectiveConfig(paths Paths, bootstrapIfMissing bool) (RuntimeConfig, error) {
	cfg, exists, err := loadConfigFile(paths.ConfigFile)
	if err != nil {
		return RuntimeConfig{}, err
	}

	envAddr := strings.TrimSpace(os.Getenv("FOCUSCORE_ADDR"))
	envDB := strings.TrimSpace(os.Getenv("FOCUSCORE_DB"))
	envToken := strings.TrimSpace(os.Getenv("SYNC_AUTH_TOKEN"))

	if !exists {
		bind := defaultBind
		if bootstrapIfMissing {
			chosen, err := chooseDefaultBind()
			if err != nil {
				if envAddr == "" {
					return RuntimeConfig{}, err
				}
			} else {
				bind = chosen
			}
		}
		cfg = Config{
			Bind:   bind,
			DBPath: paths.DBFile,
		}
		if bootstrapIfMissing && envToken == "" {
			tok, err := generateToken()
			if err != nil {
				return RuntimeConfig{}, err
			}
			cfg.Token = tok
			if err := saveConfigFile(paths, cfg); err != nil {
				return RuntimeConfig{}, err
			}
			exists = true
		}
	} else if strings.TrimSpace(cfg.Bind) == "" {
		if bootstrapIfMissing {
			chosen, err := chooseDefaultBind()
			if err != nil {
				if envAddr == "" {
					return RuntimeConfig{}, err
				}
				cfg.Bind = defaultBind
			} else {
				cfg.Bind = chosen
			}
			if envToken == "" {
				if err := saveConfigFile(paths, cfg); err != nil {
					return RuntimeConfig{}, err
				}
			}
		} else {
			cfg.Bind = defaultBind
		}
	}

	if strings.TrimSpace(cfg.DBPath) == "" {
		cfg.DBPath = paths.DBFile
	}

	rc := RuntimeConfig{
		Bind:         cfg.Bind,
		Token:        cfg.Token,
		DBPath:       cfg.DBPath,
		ConfigExists: exists,
	}
	if envAddr != "" {
		rc.Bind = envAddr
	}
	if envDB != "" {
		rc.DBPath = envDB
	}
	if envToken != "" {
		rc.Token = envToken
	}
	return rc, nil
}

func parseBindAddress(addr string) (host, port string, err error) {
	addr = strings.TrimSpace(addr)
	if addr == "" {
		return "", "", errors.New("bind address cannot be empty")
	}
	h, p, err := net.SplitHostPort(addr)
	if err != nil {
		return "", "", fmt.Errorf("invalid bind address %q (expected host:port, e.g. 0.0.0.0:5123): %w", addr, err)
	}
	portNum, err := strconv.Atoi(p)
	if err != nil || portNum < 0 || portNum > 65535 {
		return "", "", fmt.Errorf("invalid port %q in bind address %q", p, addr)
	}
	return h, p, nil
}

func isLoopbackBind(addr string) bool {
	host, _, err := parseBindAddress(addr)
	if err != nil {
		return false
	}
	if host == "" || host == "0.0.0.0" || host == "::" {
		return false
	}
	if strings.EqualFold(host, "localhost") {
		return true
	}
	ip := net.ParseIP(host)
	return ip != nil && ip.IsLoopback()
}

func validateBindAndToken(bind, token string, allowPortZero bool) error {
	_, portStr, err := parseBindAddress(bind)
	if err != nil {
		return err
	}
	if !allowPortZero && portStr == "0" {
		return fmt.Errorf("bind port must be between 1 and 65535 (got %q)", bind)
	}
	if strings.TrimSpace(token) == "" && !isLoopbackBind(bind) {
		return fmt.Errorf("refusing to bind non-loopback address %q with an empty auth token; run 'fcs install' or set SYNC_AUTH_TOKEN", bind)
	}
	return nil
}

func healthCheckURLs(bind string) []string {
	host, port, err := parseBindAddress(bind)
	if err != nil {
		return nil
	}
	switch host {
	case "", "0.0.0.0":
		return []string{"http://127.0.0.1:" + port + healthPath}
	case "::":
		return []string{
			"http://127.0.0.1:" + port + healthPath,
			"http://[::1]:" + port + healthPath,
		}
	default:
		return []string{"http://" + net.JoinHostPort(host, port) + healthPath}
	}
}

// defaultRouteIPv4 returns the local IPv4 address the OS would use for an
// outbound connection. A UDP dial does not send packets; it only asks the
// routing table to select a source interface. This keeps the pairing QR on the
// real LAN instead of a Docker/VirtualBox bridge that happens to sort first.
func defaultRouteIPv4() net.IP {
	conn, err := net.Dial("udp4", "8.8.8.8:80")
	if err != nil {
		return nil
	}
	defer conn.Close()
	if addr, ok := conn.LocalAddr().(*net.UDPAddr); ok {
		return addr.IP.To4()
	}
	return nil
}

func prioritizeIP(ips []string, preferred string) []string {
	if preferred == "" || len(ips) < 2 || ips[0] == preferred {
		return ips
	}
	for i, ip := range ips {
		if ip == preferred {
			out := make([]string, 0, len(ips))
			out = append(out, ip)
			out = append(out, ips[:i]...)
			out = append(out, ips[i+1:]...)
			return out
		}
	}
	return ips
}

func discoverURLs(bind string) (localURL string, lanURLs []string) {
	host, port, err := parseBindAddress(bind)
	if err != nil {
		return "", nil
	}
	if host != "" && host != "0.0.0.0" && host != "::" {
		u := "http://" + net.JoinHostPort(host, port)
		if isLoopbackBind(bind) {
			return u, nil
		}
		return "", []string{u}
	}

	localURL = "http://127.0.0.1:" + port
	ifaces, err := net.Interfaces()
	if err != nil {
		return localURL, nil
	}

	seen := make(map[string]struct{})
	var privateIPs, otherIPs []string
	for _, iface := range ifaces {
		if iface.Flags&net.FlagUp == 0 || iface.Flags&net.FlagLoopback != 0 {
			continue
		}
		addrs, err := iface.Addrs()
		if err != nil {
			continue
		}
		for _, a := range addrs {
			var ip net.IP
			switch v := a.(type) {
			case *net.IPNet:
				ip = v.IP
			case *net.IPAddr:
				ip = v.IP
			}
			ip4 := ip.To4()
			if ip4 == nil || ip4.IsLoopback() || ip4.IsLinkLocalUnicast() || ip4.IsUnspecified() {
				continue
			}
			s := ip4.String()
			if _, ok := seen[s]; ok {
				continue
			}
			seen[s] = struct{}{}
			if ip4.IsPrivate() {
				privateIPs = append(privateIPs, s)
			} else {
				otherIPs = append(otherIPs, s)
			}
		}
	}
	sort.Strings(privateIPs)
	sort.Strings(otherIPs)
	if routeIP := defaultRouteIPv4(); routeIP != nil {
		preferred := routeIP.String()
		privateIPs = prioritizeIP(privateIPs, preferred)
		otherIPs = prioritizeIP(otherIPs, preferred)
	}
	for _, ip := range append(privateIPs, otherIPs...) {
		lanURLs = append(lanURLs, "http://"+net.JoinHostPort(ip, port))
	}
	return localURL, lanURLs
}
