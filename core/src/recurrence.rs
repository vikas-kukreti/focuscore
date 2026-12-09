//! Recurrence rules for repeating tasks.
//!
//! Stored as plain strings/integers so the SQLite schema and JSON ABI stay simple:
//! `none`, `daily`, `weekdays`, `weekly`, `monthly`, `yearly`, `custom`.

use crate::models::Task;

/// Days since 1970-01-01 for a civil date (Howard Hinnant's algorithm).
fn days_from_civil(y: i32, m: u32, d: u32) -> i64 {
    let y = if m <= 2 { y - 1 } else { y } as i64;
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = y - era * 400; // [0, 399]
    let mp = ((m + 9) % 12) as i64; // Mar=0 … Feb=11
    let doy = (153 * mp + 2) / 5 + d as i64 - 1; // [0, 365]
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy; // [0, 146096]
    era * 146_097 + doe - 719_468
}

fn civil_from_days(z: i64) -> (i32, u32, u32) {
    let z = z + 719_468;
    let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
    let doe = z - era * 146_097; // [0, 146096]
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365; // [0, 399]
    let y = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100); // [0, 365]
    let mp = (5 * doy + 2) / 153; // [0, 11]
    let d = (doy - (153 * mp + 2) / 5 + 1) as u32; // [1, 31]
    let m = if mp < 10 { mp + 3 } else { mp - 9 } as u32; // [1, 12]
    ((if m <= 2 { y + 1 } else { y }) as i32, m, d)
}

fn days_in_month(y: i32, m: u32) -> u32 {
    match m {
        1 | 3 | 5 | 7 | 8 | 10 | 12 => 31,
        4 | 6 | 9 | 11 => 30,
        2 => {
            if (y % 4 == 0 && y % 100 != 0) || y % 400 == 0 {
                29
            } else {
                28
            }
        }
        _ => 30,
    }
}

/// 0 = Monday … 6 = Sunday.
fn weekday(z: i64) -> i64 {
    // 1970-01-01 was a Thursday (3 with Monday = 0).
    ((z + 3) % 7 + 7) % 7
}

pub fn parse_day(day: &str) -> Option<(i32, u32, u32)> {
    let mut parts = day.split('-');
    let y = parts.next()?.parse::<i32>().ok()?;
    let m = parts.next()?.parse::<u32>().ok()?;
    let d = parts.next()?.parse::<u32>().ok()?;
    if parts.next().is_some() || !(1..=12).contains(&m) || d == 0 || d > days_in_month(y, m) {
        return None;
    }
    Some((y, m, d))
}

pub fn format_day(z: i64) -> String {
    let (y, m, d) = civil_from_days(z);
    format!("{y:04}-{m:02}-{d:02}")
}

/// Parses a CSV of ISO weekdays (`1`=Mon .. `7`=Sun), sorting, deduplicating,
/// and ignoring invalid tokens.
pub fn parse_weekdays(weekdays_csv: &str) -> Vec<u32> {
    let mut days: Vec<u32> = weekdays_csv
        .split(',')
        .filter_map(|s| s.trim().parse::<u32>().ok())
        .filter(|&d| (1..=7).contains(&d))
        .collect();
    days.sort_unstable();
    days.dedup();
    days
}

/// Normalizes a weekday CSV to sorted, deduplicated ISO weekdays (`1..=7`).
pub fn normalize_weekdays(weekdays_csv: &str) -> String {
    parse_weekdays(weekdays_csv)
        .into_iter()
        .map(|d| d.to_string())
        .collect::<Vec<_>>()
        .join(",")
}

fn add_months(y: i32, m: u32, d: u32, months: i32) -> (i32, u32, u32) {
    let total_months = (y as i64) * 12 + (m as i64 - 1) + (months as i64);
    let ny = total_months.div_euclid(12) as i32;
    let nm = (total_months.rem_euclid(12) + 1) as u32;
    let nd = d.min(days_in_month(ny, nm));
    (ny, nm, nd)
}

fn add_years(y: i32, m: u32, d: u32, years: i32) -> (i32, u32, u32) {
    let ny = y + years;
    let nd = d.min(days_in_month(ny, m));
    (ny, m, nd)
}

fn next_custom_week(z: i64, interval: i32, weekdays_csv: &str) -> i64 {
    let selected = parse_weekdays(weekdays_csv);
    if selected.is_empty() {
        return z + (interval as i64) * 7;
    }
    let anchor_iso = (weekday(z) + 1) as u32;
    if let Some(&next_day) = selected.iter().find(|&&w| w > anchor_iso) {
        return z + (next_day - anchor_iso) as i64;
    }
    let anchor_monday = z - (anchor_iso - 1) as i64;
    let target_monday = anchor_monday + (interval as i64) * 7;
    target_monday + (selected[0] - 1) as i64
}

/// Advances `from_day` (YYYY-MM-DD) to the next occurrence for simple `rule`s
/// (`daily`, `weekdays`, `weekly`, `monthly`, `yearly`). Returns `None` when
/// the rule is unknown, unset, or requires custom parameters.
pub fn next_date(rule: &str, from_day: &str) -> Option<String> {
    if rule == "custom" {
        return None;
    }
    next_date_with_options(rule, 1, "day", "", from_day)
}

/// Advances `from_day` (YYYY-MM-DD) using full recurrence parameters, including
/// `custom` interval, unit (`day` | `week` | `month` | `year`), and ISO
/// weekdays CSV.
pub fn next_date_with_options(
    rule: &str,
    interval: i32,
    unit: &str,
    weekdays: &str,
    from_day: &str,
) -> Option<String> {
    let (y, m, d) = parse_day(from_day)?;
    let z = days_from_civil(y, m, d);
    let next = match rule {
        "daily" => z + 1,
        "weekdays" => {
            let mut n = z + 1;
            while weekday(n) >= 5 {
                n += 1;
            }
            n
        }
        "weekly" => z + 7,
        "monthly" => {
            let (ny, nm, nd) = add_months(y, m, d, 1);
            return Some(format!("{ny:04}-{nm:02}-{nd:02}"));
        }
        "yearly" => {
            let (ny, nm, nd) = add_years(y, m, d, 1);
            return Some(format!("{ny:04}-{nm:02}-{nd:02}"));
        }
        "custom" => {
            let clamped = interval.clamp(1, 99);
            match unit {
                "day" => z + clamped as i64,
                "week" => next_custom_week(z, clamped, weekdays),
                "month" => {
                    let (ny, nm, nd) = add_months(y, m, d, clamped);
                    return Some(format!("{ny:04}-{nm:02}-{nd:02}"));
                }
                "year" => {
                    let (ny, nm, nd) = add_years(y, m, d, clamped);
                    return Some(format!("{ny:04}-{nm:02}-{nd:02}"));
                }
                _ => return None,
            }
        }
        _ => return None,
    };
    Some(format_day(next))
}

/// Advances `from_day` (YYYY-MM-DD) to the next occurrence for `task`.
pub fn next_date_for_task(task: &Task, from_day: &str) -> Option<String> {
    next_date_with_options(
        &task.repeat_rule,
        task.repeat_interval,
        &task.repeat_unit,
        &task.repeat_weekdays,
        from_day,
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn daily_and_weekly_advance() {
        assert_eq!(
            next_date("daily", "2026-12-03").as_deref(),
            Some("2026-12-04")
        );
        assert_eq!(
            next_date("weekly", "2026-12-03").as_deref(),
            Some("2026-12-10")
        );
    }

    #[test]
    fn weekdays_skip_the_weekend() {
        // Friday -> Monday, Saturday -> Monday, Sunday -> Monday.
        assert_eq!(
            next_date("weekdays", "2026-12-04").as_deref(),
            Some("2026-12-07")
        );
        assert_eq!(
            next_date("weekdays", "2026-12-05").as_deref(),
            Some("2026-12-07")
        );
        assert_eq!(
            next_date("weekdays", "2026-12-06").as_deref(),
            Some("2026-12-07")
        );
        assert_eq!(
            next_date("weekdays", "2026-12-07").as_deref(),
            Some("2026-12-08")
        );
    }

    #[test]
    fn monthly_clamps_short_months_and_year_rollover() {
        assert_eq!(
            next_date("monthly", "2026-01-31").as_deref(),
            Some("2026-02-28")
        );
        assert_eq!(
            next_date("monthly", "2028-01-31").as_deref(),
            Some("2028-02-29")
        );
        assert_eq!(
            next_date("monthly", "2026-12-15").as_deref(),
            Some("2027-01-15")
        );
    }

    #[test]
    fn yearly_and_leap_year_clamp() {
        assert_eq!(
            next_date("yearly", "2026-12-03").as_deref(),
            Some("2027-12-03")
        );
        assert_eq!(
            next_date("yearly", "2024-02-29").as_deref(),
            Some("2025-02-28")
        );
        assert_eq!(
            next_date("yearly", "2027-02-28").as_deref(),
            Some("2028-02-28")
        );
    }

    #[test]
    fn custom_every_n_days_weeks_months_years() {
        // Every 3 days
        assert_eq!(
            next_date_with_options("custom", 3, "day", "", "2026-12-03").as_deref(),
            Some("2026-12-06")
        );
        // Interval clamped to 1..=99
        assert_eq!(
            next_date_with_options("custom", 0, "day", "", "2026-12-03").as_deref(),
            Some("2026-12-04")
        );
        assert_eq!(
            next_date_with_options("custom", 150, "day", "", "2026-01-01").as_deref(),
            Some("2026-04-10")
        );
        // Every 2 weeks with empty weekdays
        assert_eq!(
            next_date_with_options("custom", 2, "week", "", "2026-12-03").as_deref(),
            Some("2026-12-17")
        );
        // Every 2 months across year boundary and short month clamp
        assert_eq!(
            next_date_with_options("custom", 2, "month", "", "2026-12-31").as_deref(),
            Some("2027-02-28")
        );
        assert_eq!(
            next_date_with_options("custom", 13, "month", "", "2027-01-31").as_deref(),
            Some("2028-02-29")
        );
        // Every 4 years preserves Feb 29, every 2 years clamps
        assert_eq!(
            next_date_with_options("custom", 4, "year", "", "2024-02-29").as_deref(),
            Some("2028-02-29")
        );
        assert_eq!(
            next_date_with_options("custom", 2, "year", "", "2024-02-29").as_deref(),
            Some("2026-02-28")
        );
    }

    #[test]
    fn custom_weekly_selected_weekdays_and_rollover() {
        // 2026-12-07 is Monday (1), 09 is Wed (3), 11 is Fri (5).
        // Single selected weekday (Wed=3), interval=2:
        assert_eq!(
            next_date_with_options("custom", 2, "week", "3", "2026-12-07").as_deref(),
            Some("2026-12-09")
        );
        assert_eq!(
            next_date_with_options("custom", 2, "week", "3", "2026-12-09").as_deref(),
            Some("2026-12-23")
        );

        // Multiple selected weekdays (Mon=1, Wed=3, Fri=5), interval=1:
        assert_eq!(
            next_date_with_options("custom", 1, "week", "5,1,3", "2026-12-07").as_deref(),
            Some("2026-12-09")
        );
        assert_eq!(
            next_date_with_options("custom", 1, "week", "1,3,5", "2026-12-09").as_deref(),
            Some("2026-12-11")
        );
        assert_eq!(
            next_date_with_options("custom", 1, "week", "1,3,5", "2026-12-11").as_deref(),
            Some("2026-12-14")
        );

        // Rollover with interval=2: Friday 2026-12-11 -> Monday 2 weeks later (2026-12-21)
        assert_eq!(
            next_date_with_options("custom", 2, "week", "1,3,5", "2026-12-11").as_deref(),
            Some("2026-12-21")
        );
        // Sunday 2026-12-13 (7) with Tuesday(2), interval=2 -> Tuesday 2 weeks after anchor week (2026-12-22)
        assert_eq!(
            next_date_with_options("custom", 2, "week", "2", "2026-12-13").as_deref(),
            Some("2026-12-22")
        );
    }

    #[test]
    fn invalid_and_empty_weekdays_fallback() {
        // Invalid tokens stripped; if none remain, fallback to interval * 7 days.
        assert_eq!(
            next_date_with_options("custom", 2, "week", "0,8,abc,,9", "2026-12-03").as_deref(),
            Some("2026-12-17")
        );
        // Mixed valid & invalid tokens keep valid ones.
        assert_eq!(
            next_date_with_options("custom", 1, "week", "0, 5, 8, 5", "2026-12-07").as_deref(),
            Some("2026-12-11")
        );
    }

    #[test]
    fn unknown_rules_have_no_next_date() {
        assert_eq!(next_date("none", "2026-12-03"), None);
        assert_eq!(next_date("fortnightly", "2026-12-03"), None);
        assert_eq!(next_date("custom", "2026-12-03"), None);
        assert_eq!(next_date("daily", "2026-13-01"), None);
        assert_eq!(
            next_date_with_options("custom", 1, "hour", "", "2026-12-03"),
            None
        );
    }
}
