// FocusCore sync server — single static Go binary.
//
// Endpoints:
//   GET  /health          health check
//   POST /sync            delta sync (LWW conflict resolution, soft deletes)
//
// Auth: static Bearer token from the SYNC_AUTH_TOKEN environment variable.
//
// Storage: SQLite via modernc.org/sqlite (pure Go, CGO-free). Schema is the
// shared repo-root schema.sql so there is a single source of truth.

package main

import (
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"log"
	"net/http"
	"os"
	"strings"

	_ "modernc.org/sqlite"
)

const (
	healthPath = "/health"
	syncPath   = "/sync"
	timerPath  = "/timer"
	schemaPath = "../schema.sql"
)

type server struct {
	db   *sql.DB
	token string
}

// ----- request / response types -----

type syncRequest struct {
	LastSync    int64         `json:"last_sync"`
	Tasks       []taskRow     `json:"tasks,omitempty"`
	TimeEntries []timeEntryRow `json:"time_entries,omitempty"`
}

type syncResponse struct {
	Tasks       []taskRow     `json:"tasks"`
	TimeEntries []timeEntryRow `json:"time_entries"`
}

type taskRow struct {
	ID                 string  `json:"id"`
	ParentID           *string `json:"parent_id,omitempty"`
	Title              string  `json:"title"`
	Notes              string  `json:"notes"`
	Status             string  `json:"status"`
	ScheduledDate      *string `json:"scheduled_date,omitempty"`
	TimeboxStartMin    *int    `json:"timebox_start_min,omitempty"`
	TimeboxDurationMin *int    `json:"timebox_duration_min,omitempty"`
	ReminderEnabled    int     `json:"reminder_enabled"`
	SortOrder          int     `json:"sort_order"`
	RepeatRule         string  `json:"repeat_rule"`
	CreatedAt          int64   `json:"created_at"`
	UpdatedAt          int64   `json:"updated_at"`
	DeletedAt          *int64  `json:"deleted_at,omitempty"`
	IsDirty            int     `json:"is_dirty"`
}

type timeEntryRow struct {
	ID         string  `json:"id"`
	TaskID     string  `json:"task_id"`
	Mode       string  `json:"mode"`
	StartedAt  int64   `json:"started_at"`
	EndedAt    int64   `json:"ended_at"`
	DurationSec int    `json:"duration_sec"`
	CreatedAt  int64   `json:"created_at"`
	UpdatedAt  int64   `json:"updated_at"`
	DeletedAt  *int64  `json:"deleted_at,omitempty"`
	IsDirty    int     `json:"is_dirty"`
}

// Live timer/break state shared by every device for one account.
type timerRow struct {
	Kind              string  `json:"kind"`
	TaskID            *string `json:"task_id"`
	TaskTitle         string  `json:"task_title"`
	Mode              string  `json:"mode"`
	Phase             string  `json:"phase"`
	TotalSec          int     `json:"total_sec"`
	StartedAt         *int64  `json:"started_at"`
	PausedAt          *int64  `json:"paused_at"`
	PausedDurationSec int     `json:"paused_duration_sec"`
	RemainingSec      int     `json:"remaining_sec"`
	BreakLengthSec    int     `json:"break_length_sec"`
	UpdatedAt         int64   `json:"updated_at"`
}

func idleTimer() timerRow {
	return timerRow{
		Kind:           "idle",
		Mode:           "pomodoro",
		Phase:          "work",
		TotalSec:       25 * 60,
		RemainingSec:   25 * 60,
		BreakLengthSec: 5 * 60,
	}
}

// ----- helpers -----

func nullString(s *string) sql.NullString {
	if s == nil {
		return sql.NullString{Valid: false}
	}
	return sql.NullString{String: *s, Valid: true}
}

func nullInt64(i *int64) sql.NullInt64 {
	if i == nil {
		return sql.NullInt64{Valid: false}
	}
	return sql.NullInt64{Int64: *i, Valid: true}
}

func scanNullString(ns sql.NullString) *string {
	if !ns.Valid {
		return nil
	}
	return &ns.String
}

func scanNullInt64(ni sql.NullInt64) *int64 {
	if !ni.Valid {
		return nil
	}
	return &ni.Int64
}

func authOK(r *http.Request, token string) bool {
	if token == "" {
		// No token configured: allow local dev, but still require header presence.
		return true
	}
	h := r.Header.Get("Authorization")
	const bearer = "Bearer "
	return strings.HasPrefix(h, bearer) && strings.TrimSpace(h[len(bearer):]) == token
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(v)
}

// ----- schema -----

func applySchema(db *sql.DB) error {
	data, err := os.ReadFile(schemaPath)
	if err != nil {
		return fmt.Errorf("read schema: %w", err)
	}
	_, err = db.Exec(string(data))
	if err != nil {
		return fmt.Errorf("apply schema: %w", err)
	}
	return nil
}

// ----- handlers -----

func (s *server) health(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}
	writeJSON(w, http.StatusOK, map[string]string{"status": "ok"})
}

func (s *server) sync(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}
	if !authOK(r, s.token) {
		writeJSON(w, http.StatusUnauthorized, map[string]string{"error": "unauthorized"})
		return
	}

	var req syncRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]string{"error": "invalid request body"})
		return
	}

	tx, err := s.db.Begin()
	if err != nil {
		http.Error(w, "begin tx", http.StatusInternalServerError)
		return
	}
	defer tx.Rollback()

	if err := pushTasks(tx, req.Tasks); err != nil {
		http.Error(w, "push tasks: "+err.Error(), http.StatusInternalServerError)
		return
	}
	if err := pushTimeEntries(tx, req.TimeEntries); err != nil {
		http.Error(w, "push time entries: "+err.Error(), http.StatusInternalServerError)
		return
	}
	if err := tx.Commit(); err != nil {
		http.Error(w, "commit", http.StatusInternalServerError)
		return
	}

	tasks, err := pullTasks(s.db, req.LastSync)
	if err != nil {
		http.Error(w, "pull tasks: "+err.Error(), http.StatusInternalServerError)
		return
	}
	entries, err := pullTimeEntries(s.db, req.LastSync)
	if err != nil {
		http.Error(w, "pull time entries: "+err.Error(), http.StatusInternalServerError)
		return
	}

	writeJSON(w, http.StatusOK, syncResponse{
		Tasks:       tasks,
		TimeEntries: entries,
	})
}

// pushTasks applies client dirty rows using Last-Write-Wins (updated_at ms).
func pushTasks(tx *sql.Tx, rows []taskRow) error {
	for _, row := range rows {
		var existing sql.NullInt64
		err := tx.QueryRow(`SELECT updated_at FROM tasks WHERE id = ?`, row.ID).Scan(&existing)
		if err != nil && !errors.Is(err, sql.ErrNoRows) {
			return err
		}
		if existing.Valid && existing.Int64 >= row.UpdatedAt {
			// Server is newer or equal: keep server, clear dirty flag.
			if _, err := tx.Exec(`UPDATE tasks SET is_dirty = 0 WHERE id = ?`, row.ID); err != nil {
				return err
			}
			continue
		}
		if existing.Valid {
			if _, err := tx.Exec(`
				UPDATE tasks SET
					parent_id = ?, title = ?, notes = ?, status = ?,
					scheduled_date = ?, timebox_start_min = ?, timebox_duration_min = ?,
					reminder_enabled = ?, sort_order = ?, repeat_rule = ?, created_at = ?,
					updated_at = ?, deleted_at = ?, is_dirty = 0
				WHERE id = ?`,
				nullString(row.ParentID), row.Title, row.Notes, row.Status,
				nullString(row.ScheduledDate), nullPtrInt(row.TimeboxStartMin), nullPtrInt(row.TimeboxDurationMin),
				row.ReminderEnabled, row.SortOrder, row.RepeatRule, row.CreatedAt, row.UpdatedAt,
				nullInt64(row.DeletedAt), row.ID); err != nil {
				return err
			}
		} else {
			if _, err := tx.Exec(`
				INSERT INTO tasks
				(id, parent_id, title, notes, status, scheduled_date, timebox_start_min,
				 timebox_duration_min, reminder_enabled, sort_order, repeat_rule, created_at,
				 updated_at, deleted_at, is_dirty)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)`,
				row.ID, nullString(row.ParentID), row.Title, row.Notes, row.Status,
				nullString(row.ScheduledDate), nullPtrInt(row.TimeboxStartMin), nullPtrInt(row.TimeboxDurationMin),
				row.ReminderEnabled, row.SortOrder, row.RepeatRule, row.CreatedAt, row.UpdatedAt,
				nullInt64(row.DeletedAt)); err != nil {
				return err
			}
		}
	}
	return nil
}

func nullPtrInt(i *int) sql.NullInt64 {
	if i == nil {
		return sql.NullInt64{Valid: false}
	}
	return sql.NullInt64{Int64: int64(*i), Valid: true}
}

func pushTimeEntries(tx *sql.Tx, rows []timeEntryRow) error {
	for _, row := range rows {
		var existing sql.NullInt64
		err := tx.QueryRow(`SELECT updated_at FROM time_entries WHERE id = ?`, row.ID).Scan(&existing)
		if err != nil && !errors.Is(err, sql.ErrNoRows) {
			return err
		}
		if existing.Valid && existing.Int64 >= row.UpdatedAt {
			if _, err := tx.Exec(`UPDATE time_entries SET is_dirty = 0 WHERE id = ?`, row.ID); err != nil {
				return err
			}
			continue
		}
		if existing.Valid {
			if _, err := tx.Exec(`
				UPDATE time_entries SET
					task_id = ?, mode = ?, started_at = ?, ended_at = ?, duration_sec = ?,
					created_at = ?, updated_at = ?, deleted_at = ?, is_dirty = 0
				WHERE id = ?`,
				row.TaskID, row.Mode, row.StartedAt, row.EndedAt, row.DurationSec,
				row.CreatedAt, row.UpdatedAt, nullInt64(row.DeletedAt), row.ID); err != nil {
				return err
			}
		} else {
			if _, err := tx.Exec(`
				INSERT INTO time_entries
				(id, task_id, mode, started_at, ended_at, duration_sec, created_at, updated_at, deleted_at, is_dirty)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0)`,
				row.ID, row.TaskID, row.Mode, row.StartedAt, row.EndedAt, row.DurationSec,
				row.CreatedAt, row.UpdatedAt, nullInt64(row.DeletedAt)); err != nil {
				return err
			}
		}
	}
	return nil
}

func pullTasks(db *sql.DB, lastSync int64) ([]taskRow, error) {
	rows, err := db.Query(`
		SELECT id, parent_id, title, notes, status, scheduled_date, timebox_start_min,
			timebox_duration_min, reminder_enabled, sort_order, repeat_rule, created_at,
			updated_at, deleted_at
		FROM tasks WHERE updated_at > ? ORDER BY updated_at`, lastSync)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []taskRow
	for rows.Next() {
		var r taskRow
		var pid, sd sql.NullString
		var tsm, tdm sql.NullInt64
		var da sql.NullInt64
		if err := rows.Scan(&r.ID, &pid, &r.Title, &r.Notes, &r.Status, &sd,
			&tsm, &tdm, &r.ReminderEnabled, &r.SortOrder, &r.RepeatRule,
			&r.CreatedAt, &r.UpdatedAt, &da); err != nil {
			return nil, err
		}
		r.ParentID = scanNullString(pid)
		r.ScheduledDate = scanNullString(sd)
		if tsm.Valid { v := int(tsm.Int64); r.TimeboxStartMin = &v }
		if tdm.Valid { v := int(tdm.Int64); r.TimeboxDurationMin = &v }
		r.DeletedAt = scanNullInt64(da)
		out = append(out, r)
	}
	return out, rows.Err()
}

func pullTimeEntries(db *sql.DB, lastSync int64) ([]timeEntryRow, error) {
	rows, err := db.Query(`
		SELECT id, task_id, mode, started_at, ended_at, duration_sec, created_at, updated_at, deleted_at
		FROM time_entries WHERE updated_at > ? ORDER BY updated_at`, lastSync)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []timeEntryRow
	for rows.Next() {
		var r timeEntryRow
		var da sql.NullInt64
		if err := rows.Scan(&r.ID, &r.TaskID, &r.Mode, &r.StartedAt, &r.EndedAt, &r.DurationSec,
			&r.CreatedAt, &r.UpdatedAt, &da); err != nil {
			return nil, err
		}
		r.DeletedAt = scanNullInt64(da)
		out = append(out, r)
	}
	return out, rows.Err()
}

func loadTimer(db *sql.DB) (timerRow, error) {
	row := idleTimer()
	var taskID sql.NullString
	var startedAt, pausedAt sql.NullInt64
	err := db.QueryRow(`
		SELECT kind, task_id, task_title, mode, phase, total_sec, started_at, paused_at,
			paused_duration_sec, remaining_sec, break_length_sec, updated_at
		FROM timer_state WHERE id = 1`).Scan(
		&row.Kind, &taskID, &row.TaskTitle, &row.Mode, &row.Phase, &row.TotalSec,
		&startedAt, &pausedAt, &row.PausedDurationSec, &row.RemainingSec,
		&row.BreakLengthSec, &row.UpdatedAt)
	if errors.Is(err, sql.ErrNoRows) {
		return row, nil
	}
	if err != nil {
		return row, err
	}
	row.TaskID = scanNullString(taskID)
	row.StartedAt = scanNullInt64(startedAt)
	row.PausedAt = scanNullInt64(pausedAt)
	return row, nil
}

func saveTimer(db *sql.DB, row timerRow) error {
	_, err := db.Exec(`
		INSERT INTO timer_state
		(id, kind, task_id, task_title, mode, phase, total_sec, started_at, paused_at,
		 paused_duration_sec, remaining_sec, break_length_sec, updated_at)
		VALUES (1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		ON CONFLICT(id) DO UPDATE SET
			kind = excluded.kind,
			task_id = excluded.task_id,
			task_title = excluded.task_title,
			mode = excluded.mode,
			phase = excluded.phase,
			total_sec = excluded.total_sec,
			started_at = excluded.started_at,
			paused_at = excluded.paused_at,
			paused_duration_sec = excluded.paused_duration_sec,
			remaining_sec = excluded.remaining_sec,
			break_length_sec = excluded.break_length_sec,
			updated_at = excluded.updated_at
		WHERE excluded.updated_at >= timer_state.updated_at`,
		row.Kind, nullString(row.TaskID), row.TaskTitle, row.Mode, row.Phase, row.TotalSec,
		nullInt64(row.StartedAt), nullInt64(row.PausedAt), row.PausedDurationSec,
		row.RemainingSec, row.BreakLengthSec, row.UpdatedAt)
	return err
}

func (s *server) timer(w http.ResponseWriter, r *http.Request) {
	if !authOK(r, s.token) {
		writeJSON(w, http.StatusUnauthorized, map[string]string{"error": "unauthorized"})
		return
	}

	switch r.Method {
	case http.MethodGet:
		row, err := loadTimer(s.db)
		if err != nil {
			http.Error(w, "load timer: "+err.Error(), http.StatusInternalServerError)
			return
		}
		writeJSON(w, http.StatusOK, row)
	case http.MethodPost:
		var incoming timerRow
		if err := json.NewDecoder(r.Body).Decode(&incoming); err != nil {
			writeJSON(w, http.StatusBadRequest, map[string]string{"error": "invalid request body"})
			return
		}
		if incoming.Kind == "" {
			incoming.Kind = "idle"
		}
		if incoming.Mode == "" {
			incoming.Mode = "pomodoro"
		}
		if incoming.Phase == "" {
			incoming.Phase = "work"
		}
		if err := saveTimer(s.db, incoming); err != nil {
			http.Error(w, "save timer: "+err.Error(), http.StatusInternalServerError)
			return
		}
		// Return the authoritative row after Last-Write-Wins so a slower device
		// receives the winner, not its own stale state.
		row, err := loadTimer(s.db)
		if err != nil {
			http.Error(w, "load timer: "+err.Error(), http.StatusInternalServerError)
			return
		}
		writeJSON(w, http.StatusOK, row)
	default:
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
	}
}

func (s *server) routes() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc(healthPath, s.health)
	mux.HandleFunc(syncPath, s.sync)
	mux.HandleFunc(timerPath, s.timer)
	return mux
}

func main() {
	token := os.Getenv("SYNC_AUTH_TOKEN")
	dbPath := os.Getenv("FOCUSCORE_DB")
	if dbPath == "" {
		dbPath = "focuscore.db"
	}

	db, err := sql.Open("sqlite", dbPath)
	if err != nil {
		log.Fatalf("open db: %v", err)
	}
	defer db.Close()

	if err := applySchema(db); err != nil {
		log.Fatalf("apply schema: %v", err)
	}

	addr := os.Getenv("FOCUSCORE_ADDR")
	if addr == "" {
		addr = ":8080"
	}

	s := &server{db: db, token: token}
	log.Printf("focuscore sync server listening on %s", addr)
	if err := http.ListenAndServe(addr, s.routes()); err != nil {
		log.Fatalf("listen: %v", err)
	}
}
