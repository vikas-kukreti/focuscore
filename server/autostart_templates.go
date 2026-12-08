package main

import (
	"bytes"
	"encoding/xml"
	"fmt"
	"strings"
)

const (
	systemdServiceName = "focuscore-server.service"
	launchdLabel       = "com.focuscore.server"
)

func formatSystemdExecArg(arg string) string {
	if strings.ContainsAny(arg, " \t\n\"'\\") {
		escaped := strings.ReplaceAll(arg, `\`, `\\`)
		escaped = strings.ReplaceAll(escaped, `"`, `\"`)
		return `"` + escaped + `"`
	}
	return arg
}

func renderSystemdUnit(exePath string) string {
	execStart := formatSystemdExecArg(exePath) + " serve"
	return fmt.Sprintf(`[Unit]
Description=FocusCore Sync Server
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
ExecStart=%s
Restart=on-failure
RestartSec=3

[Install]
WantedBy=default.target
`, execStart)
}

func xmlEscape(s string) (string, error) {
	var buf bytes.Buffer
	if err := xml.EscapeText(&buf, []byte(s)); err != nil {
		return "", err
	}
	return buf.String(), nil
}

func renderLaunchdPlist(exePath, logFile string) (string, error) {
	escExe, err := xmlEscape(exePath)
	if err != nil {
		return "", err
	}
	escLog, err := xmlEscape(logFile)
	if err != nil {
		return "", err
	}
	return fmt.Sprintf(`<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>Label</key>
	<string>%s</string>
	<key>ProgramArguments</key>
	<array>
		<string>%s</string>
		<string>serve</string>
	</array>
	<key>RunAtLoad</key>
	<true/>
	<key>StandardOutPath</key>
	<string>%s</string>
	<key>StandardErrorPath</key>
	<string>%s</string>
</dict>
</plist>
`, launchdLabel, escExe, escLog, escLog), nil
}
