package main

import (
	"bytes"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"database/sql"

	_ "modernc.org/sqlite"
)

const testToken = "test-token-123"

// newTestServer opens a fresh temp SQLite DB, applies the shared schema, and
// returns an httptest server serving the routes with bearer auth enabled.
func newTestServer(t *testing.T) *httptest.Server {
	t.Helper()
	dbPath := t.TempDir() + "/focuscore.db"
	db, err := sql.Open("sqlite", dbPath)
	if err != nil {
		t.Fatalf("open db: %v", err)
	}
	s := &server{db: db, token: testToken}
	if err := applySchema(db); err != nil {
		t.Fatalf("apply schema: %v", err)
	}
	return httptest.NewServer(s.routes())
}

func postSync(t *testing.T, srv *httptest.Server, body any, token string) (*http.Response, []byte) {
	t.Helper()
	var b []byte
	if body != nil {
		var err error
		b, err = json.Marshal(body)
		if err != nil {
			t.Fatalf("marshal: %v", err)
		}
	}
	req, err := http.NewRequest(http.MethodPost, srv.URL+"/sync", bytes.NewReader(b))
	if err != nil {
		t.Fatal(err)
	}
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	req.Header.Set("Content-Type", "application/json")
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("do: %v", err)
	}
	defer resp.Body.Close()
	out, err := io.ReadAll(resp.Body)
	if err != nil {
		t.Fatalf("read: %v", err)
	}
	return resp, out
}

func unmarshalSync(t *testing.T, out []byte) syncResponse {
	t.Helper()
	var sr syncResponse
	if err := json.Unmarshal(out, &sr); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	return sr
}

func TestHealth(t *testing.T) {
	srv := newTestServer(t)
	defer srv.Close()
	resp, err := http.Get(srv.URL + "/health")
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("health status = %d, want 200", resp.StatusCode)
	}
}

func TestSyncRequiresAuth(t *testing.T) {
	srv := newTestServer(t)
	defer srv.Close()
	resp, _ := postSync(t, srv, &syncRequest{}, "")
	if resp.StatusCode != http.StatusUnauthorized {
		t.Fatalf("unauthed sync = %d, want 401", resp.StatusCode)
	}
}

func TestSyncPushAndPullRoundTrip(t *testing.T) {
	srv := newTestServer(t)
	defer srv.Close()

	now := time.Now().UnixMilli()
	task := taskRow{
		ID:              "task-1",
		Title:           "Write docs",
		Notes:           "draft the PRD",
		Status:          "todo",
		SortOrder:       1,
		CreatedAt:       now,
		UpdatedAt:       now,
		ReminderEnabled: 1,
	}

	resp, out := postSync(t, srv, &syncRequest{LastSync: 0, Tasks: []taskRow{task}}, testToken)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("push sync = %d, want 200", resp.StatusCode)
	}
	sr := unmarshalSync(t, out)
	if len(sr.Tasks) != 1 || sr.Tasks[0].ID != "task-1" {
		t.Fatalf("expected pushed task back, got %+v", sr.Tasks)
	}

	// Sync again with last_sync beyond updated_at -> nothing new.
	resp2, out2 := postSync(t, srv, &syncRequest{LastSync: now + 1}, testToken)
	if resp2.StatusCode != http.StatusOK {
		t.Fatalf("second sync = %d", resp2.StatusCode)
	}
	sr2 := unmarshalSync(t, out2)
	if len(sr2.Tasks) != 0 {
		t.Fatalf("expected empty after last_sync, got %d tasks", len(sr2.Tasks))
	}
}

func TestSyncLWWServerWins(t *testing.T) {
	srv := newTestServer(t)
	defer srv.Close()

	now := time.Now().UnixMilli()
	// Seed server with a newer version by pushing first.
	seed := taskRow{ID: "task-lww", Title: "server version", UpdatedAt: now + 1000}
	if _, out := postSync(t, srv, &syncRequest{LastSync: 0, Tasks: []taskRow{seed}}, testToken); out == nil {
		t.Fatal("no response")
	}

	// Client pushes an older version -> server should win.
	old := taskRow{ID: "task-lww", Title: "client stale version", UpdatedAt: now}
	postSync(t, srv, &syncRequest{LastSync: 0, Tasks: []taskRow{old}}, testToken)

	resp, out := postSync(t, srv, &syncRequest{LastSync: 0}, testToken)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("sync status = %d, want 200", resp.StatusCode)
	}
	sr := unmarshalSync(t, out)
	if len(sr.Tasks) != 1 || sr.Tasks[0].Title != "server version" {
		t.Fatalf("LWW: expected server version, got %+v", sr.Tasks)
	}
}

func TestSyncLWWClientWins(t *testing.T) {
	srv := newTestServer(t)
	defer srv.Close()

	now := time.Now().UnixMilli()
	seed := taskRow{ID: "task-lww2", Title: "server old", UpdatedAt: now}
	postSync(t, srv, &syncRequest{LastSync: 0, Tasks: []taskRow{seed}}, testToken)

	// Client pushes newer -> client wins.
	fresh := taskRow{ID: "task-lww2", Title: "client fresh", UpdatedAt: now + 5000}
	postSync(t, srv, &syncRequest{LastSync: 0, Tasks: []taskRow{fresh}}, testToken)

	resp, out := postSync(t, srv, &syncRequest{LastSync: 0}, testToken)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("sync status = %d, want 200", resp.StatusCode)
	}
	sr := unmarshalSync(t, out)
	if len(sr.Tasks) != 1 || sr.Tasks[0].Title != "client fresh" {
		t.Fatalf("LWW: expected client fresh, got %+v", sr.Tasks)
	}
}

func postTimer(t *testing.T, srv *httptest.Server, body any, token string) (*http.Response, []byte) {
	t.Helper()
	b, err := json.Marshal(body)
	if err != nil {
		t.Fatalf("marshal: %v", err)
	}
	req, err := http.NewRequest(http.MethodPost, srv.URL+"/timer", bytes.NewReader(b))
	if err != nil {
		t.Fatal(err)
	}
	req.Header.Set("Authorization", "Bearer "+token)
	req.Header.Set("Content-Type", "application/json")
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("do: %v", err)
	}
	defer resp.Body.Close()
	out, err := io.ReadAll(resp.Body)
	if err != nil {
		t.Fatalf("read: %v", err)
	}
	return resp, out
}

func TestTimerLWWAndBreakStateRoundTrip(t *testing.T) {
	srv := newTestServer(t)
	defer srv.Close()

	now := time.Now().UnixMilli()
	started := now
	server := timerRow{
		Kind: "running", Mode: "pomodoro", Phase: "work", TotalSec: 1500,
		StartedAt: &started, RemainingSec: 1500, BreakLengthSec: 300, UpdatedAt: now + 1000,
	}
	resp, out := postTimer(t, srv, server, testToken)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("post timer = %d, want 200", resp.StatusCode)
	}
	var got timerRow
	if err := json.Unmarshal(out, &got); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	if got.Kind != "running" || got.BreakLengthSec != 300 {
		t.Fatalf("unexpected timer row: %+v", got)
	}

	// Slower device tries to overwrite with an older snapshot: server must win.
	old := server
	old.Phase = "break"
	old.UpdatedAt = now
	_, out = postTimer(t, srv, old, testToken)
	if err := json.Unmarshal(out, &got); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	if got.Phase != "work" {
		t.Fatalf("LWW: expected server work phase, got %+v", got)
	}

	// A newer break snapshot wins and is returned to the other device.
	server.Phase = "break"
	server.UpdatedAt = now + 2000
	_, out = postTimer(t, srv, server, testToken)
	if err := json.Unmarshal(out, &got); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	if got.Phase != "break" {
		t.Fatalf("expected break phase, got %+v", got)
	}

	// Auth is still required.
	req, _ := http.NewRequest(http.MethodGet, srv.URL+"/timer", nil)
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusUnauthorized {
		t.Fatalf("unauthed timer = %d, want 401", resp.StatusCode)
	}
}

func TestSyncSoftDeletePropagates(t *testing.T) {
	srv := newTestServer(t)
	defer srv.Close()

	now := time.Now().UnixMilli()
	delAt := now + 100
	deleted := taskRow{ID: "task-del", Title: "gone", UpdatedAt: now, DeletedAt: &delAt}
	postSync(t, srv, &syncRequest{LastSync: 0, Tasks: []taskRow{deleted}}, testToken)

	resp, out := postSync(t, srv, &syncRequest{LastSync: 0}, testToken)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("sync status = %d, want 200", resp.StatusCode)
	}
	sr := unmarshalSync(t, out)
	if len(sr.Tasks) != 1 || sr.Tasks[0].DeletedAt == nil || *sr.Tasks[0].DeletedAt != delAt {
		t.Fatalf("expected soft-deleted task with deleted_at, got %+v", sr.Tasks)
	}
}

func TestSyncRepeatRuleAndTimeEntriesRoundTrip(t *testing.T) {
	srv := newTestServer(t)
	defer srv.Close()

	now := time.Now().UnixMilli()
	parent := taskRow{
		ID:              "parent-1",
		Title:           "Deep work",
		Status:          "todo",
		RepeatRule:      "weekdays",
		CreatedAt:       now,
		UpdatedAt:       now,
		ReminderEnabled: 1,
	}
	entry := timeEntryRow{
		ID:          "entry-1",
		TaskID:      "parent-1",
		Mode:        "pomodoro",
		StartedAt:   now - 1500_000,
		EndedAt:     now,
		DurationSec: 1500,
		CreatedAt:   now,
		UpdatedAt:   now,
	}
	resp, out := postSync(t, srv, &syncRequest{
		LastSync:    0,
		Tasks:       []taskRow{parent},
		TimeEntries: []timeEntryRow{entry},
	}, testToken)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("sync status = %d, want 200", resp.StatusCode)
	}
	sr := unmarshalSync(t, out)
	if len(sr.Tasks) != 1 || sr.Tasks[0].RepeatRule != "weekdays" {
		t.Fatalf("expected repeat_rule weekdays, got %+v", sr.Tasks)
	}
	if len(sr.TimeEntries) != 1 || sr.TimeEntries[0].DurationSec != 1500 {
		t.Fatalf("expected time entry with 1500s, got %+v", sr.TimeEntries)
	}
}

func intPtr(v int) *int       { return &v }
func int64Ptr(v int64) *int64 { return &v }
func strPtr(v string) *string { return &v }

func TestSyncSchedulingFieldsRoundTrip(t *testing.T) {
	srv := newTestServer(t)
	defer srv.Close()

	now := time.Now().UnixMilli()
	snooze := now + 600_000
	task := taskRow{
		ID:                "sched-1",
		Title:             "Weekly planning",
		Status:            "todo",
		ScheduledDate:     strPtr("2026-12-09"),
		ScheduledTimeMin:  intPtr(540),
		DurationMin:       intPtr(45),
		ReminderEnabled:   1,
		ReminderTimeMin:   intPtr(540),
		ReminderOffsetMin: 1440,
		SnoozedUntilMs:    int64Ptr(snooze),
		RepeatRule:        "custom",
		RepeatInterval:    2,
		RepeatUnit:        "week",
		RepeatWeekdays:    "1,3,5",
		CreatedAt:         now,
		UpdatedAt:         now,
	}

	resp, out := postSync(t, srv, &syncRequest{LastSync: 0, Tasks: []taskRow{task}}, testToken)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("push sync = %d, want 200", resp.StatusCode)
	}
	sr := unmarshalSync(t, out)
	if len(sr.Tasks) != 1 {
		t.Fatalf("expected 1 task, got %d", len(sr.Tasks))
	}
	got := sr.Tasks[0]
	if got.ScheduledTimeMin == nil || *got.ScheduledTimeMin != 540 {
		t.Fatalf("scheduled_time_min = %v, want 540", got.ScheduledTimeMin)
	}
	if got.DurationMin == nil || *got.DurationMin != 45 {
		t.Fatalf("duration_min = %v, want 45", got.DurationMin)
	}
	if got.ReminderTimeMin == nil || *got.ReminderTimeMin != 540 {
		t.Fatalf("reminder_time_min = %v, want 540", got.ReminderTimeMin)
	}
	if got.ReminderOffsetMin != 1440 {
		t.Fatalf("reminder_offset_min = %d, want 1440", got.ReminderOffsetMin)
	}
	if got.SnoozedUntilMs == nil || *got.SnoozedUntilMs != snooze {
		t.Fatalf("snoozed_until_ms = %v, want %d", got.SnoozedUntilMs, snooze)
	}
	if got.RepeatRule != "custom" || got.RepeatInterval != 2 || got.RepeatUnit != "week" || got.RepeatWeekdays != "1,3,5" {
		t.Fatalf("unexpected repeat fields: %+v", got)
	}

	// Update clearing nullable fields.
	task.ScheduledTimeMin = nil
	task.DurationMin = nil
	task.ReminderTimeMin = nil
	task.SnoozedUntilMs = nil
	task.ReminderOffsetMin = 0
	task.RepeatRule = "yearly"
	task.RepeatInterval = 1
	task.RepeatUnit = "year"
	task.RepeatWeekdays = ""
	task.UpdatedAt = now + 1000

	resp2, out2 := postSync(t, srv, &syncRequest{LastSync: now, Tasks: []taskRow{task}}, testToken)
	if resp2.StatusCode != http.StatusOK {
		t.Fatalf("update sync = %d, want 200", resp2.StatusCode)
	}
	sr2 := unmarshalSync(t, out2)
	if len(sr2.Tasks) != 1 {
		t.Fatalf("expected 1 updated task, got %d", len(sr2.Tasks))
	}
	got2 := sr2.Tasks[0]
	if got2.ScheduledTimeMin != nil || got2.DurationMin != nil || got2.ReminderTimeMin != nil || got2.SnoozedUntilMs != nil {
		t.Fatalf("expected cleared nullable fields, got %+v", got2)
	}
	if got2.RepeatRule != "yearly" || got2.RepeatUnit != "year" {
		t.Fatalf("unexpected updated repeat fields: %+v", got2)
	}
}

func TestSyncOldPayloadDefaults(t *testing.T) {
	srv := newTestServer(t)
	defer srv.Close()

	now := time.Now().UnixMilli()
	raw := map[string]any{
		"last_sync": 0,
		"tasks": []map[string]any{
			{
				"id":               "legacy-payload-1",
				"title":            "From old client",
				"notes":            "",
				"status":           "todo",
				"reminder_enabled": 1,
				"sort_order":       0,
				"repeat_rule":      "daily",
				"created_at":       now,
				"updated_at":       now,
				"is_dirty":         1,
			},
		},
	}
	resp, out := postSync(t, srv, raw, testToken)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("legacy payload sync = %d, want 200", resp.StatusCode)
	}
	sr := unmarshalSync(t, out)
	if len(sr.Tasks) != 1 {
		t.Fatalf("expected 1 task, got %d", len(sr.Tasks))
	}
	got := sr.Tasks[0]
	if got.RepeatInterval != 1 || got.RepeatUnit != "day" || got.RepeatWeekdays != "" || got.ReminderOffsetMin != 0 {
		t.Fatalf("unexpected defaults for legacy payload: %+v", got)
	}
	if got.ScheduledTimeMin != nil || got.DurationMin != nil || got.ReminderTimeMin != nil || got.SnoozedUntilMs != nil {
		t.Fatalf("expected nil nullable fields for legacy payload, got %+v", got)
	}
}

func TestLegacyDatabaseMigration(t *testing.T) {
	dbPath := t.TempDir() + "/legacy-v0314.db"
	rawDB, err := sql.Open("sqlite", dbPath)
	if err != nil {
		t.Fatalf("open legacy db: %v", err)
	}
	_, err = rawDB.Exec(`
		CREATE TABLE tasks (
			id TEXT PRIMARY KEY,
			parent_id TEXT NULL,
			title TEXT NOT NULL,
			notes TEXT NOT NULL DEFAULT '',
			status TEXT NOT NULL DEFAULT 'todo',
			scheduled_date TEXT NULL,
			timebox_start_min INTEGER NULL,
			timebox_duration_min INTEGER NULL,
			reminder_enabled INTEGER NOT NULL DEFAULT 1,
			sort_order INTEGER NOT NULL DEFAULT 0,
			repeat_rule TEXT NOT NULL DEFAULT 'none',
			created_at INTEGER NOT NULL,
			updated_at INTEGER NOT NULL,
			deleted_at INTEGER NULL,
			is_dirty INTEGER NOT NULL DEFAULT 1
		);
		INSERT INTO tasks (id, title, scheduled_date, repeat_rule, created_at, updated_at)
		VALUES ('pre-1', 'Existing server task', '2026-12-09', 'weekly', 1000, 2000);
	`)
	if err != nil {
		t.Fatalf("seed legacy db: %v", err)
	}
	_ = rawDB.Close()

	db, err := openDatabase(dbPath)
	if err != nil {
		t.Fatalf("openDatabase upgrade: %v", err)
	}
	defer db.Close()

	srv := httptest.NewServer((&server{db: db, token: testToken}).routes())
	defer srv.Close()

	resp, out := postSync(t, srv, &syncRequest{LastSync: 0}, testToken)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("pull after migration = %d, want 200", resp.StatusCode)
	}
	sr := unmarshalSync(t, out)
	if len(sr.Tasks) != 1 || sr.Tasks[0].ID != "pre-1" {
		t.Fatalf("expected existing row preserved, got %+v", sr.Tasks)
	}
	got := sr.Tasks[0]
	if got.Title != "Existing server task" || got.RepeatRule != "weekly" {
		t.Fatalf("existing row mutated: %+v", got)
	}
	if got.RepeatInterval != 1 || got.RepeatUnit != "day" || got.RepeatWeekdays != "" || got.ReminderOffsetMin != 0 {
		t.Fatalf("unexpected migrated column defaults: %+v", got)
	}
	if got.ScheduledTimeMin != nil || got.DurationMin != nil || got.ReminderTimeMin != nil || got.SnoozedUntilMs != nil {
		t.Fatalf("expected nil migrated nullable columns, got %+v", got)
	}
}
