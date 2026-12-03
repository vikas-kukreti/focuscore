//! Recurrence rules for repeating tasks.
//!
//! Stored as a plain string so the SQLite schema and the JSON ABI stay simple:
//! `none`, `daily`, `weekdays`, `weekly`, `monthly`.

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

/// Advances `from_day` (YYYY-MM-DD) to the next occurrence for `rule`. Returns
/// `None` when the rule is unknown or unset.
pub fn next_date(rule: &str, from_day: &str) -> Option<String> {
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
            let (mut ny, mut nm) = (y, m + 1);
            if nm > 12 {
                nm = 1;
                ny += 1;
            }
            let nd = d.min(days_in_month(ny, nm));
            return Some(format!("{ny:04}-{nm:02}-{nd:02}"));
        }
        _ => return None,
    };
    Some(format_day(next))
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
    fn unknown_rules_have_no_next_date() {
        assert_eq!(next_date("none", "2026-12-03"), None);
        assert_eq!(next_date("fortnightly", "2026-12-03"), None);
        assert_eq!(next_date("daily", "2026-13-01"), None);
    }
}
