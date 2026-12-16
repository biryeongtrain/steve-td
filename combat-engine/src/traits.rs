//! Runtime trait arithmetic. Parameters come from the active balance snapshot.
pub fn slot_scale(primary: bool, secondary: bool, full: f64, half: f64) -> f64 {
    (if primary { full } else { 0.0 }) + if secondary { half } else { 0.0 }
}

pub fn java_round(value: f64) -> i64 {
    // floor(x + 0.5) can round up one ULP too early.
    let floor = value.floor();
    (if value - floor >= 0.5 {
        floor + 1.0
    } else {
        floor
    }) as i64
}

pub fn payout(flat: f64, income: f64, rate: f64, scale: f64) -> f64 {
    java_round((flat + income.max(0.0) * rate) * scale).max(0) as f64
}

pub fn timing(value: f64, multiplier: f64, minimum: i32) -> i32 {
    (java_round(value * multiplier) as i32).max(minimum)
}

pub fn sell_rate(fallback: f64, configured: f64, scale: f64) -> f64 {
    (fallback + (configured - fallback) * scale).clamp(0.0, 1.0)
}

pub fn conditional(
    health: f64,
    maximum: f64,
    debuffed: bool,
    ruthless: f64,
    giant: (f64, f64),
    finisher: (f64, f64),
) -> f64 {
    let mut bonus = if debuffed { ruthless } else { 0.0 };
    if health >= giant.0 {
        bonus += giant.1;
    }
    if maximum > 0.0 && health / maximum <= finisher.0 {
        bonus += finisher.1;
    }
    bonus.max(0.0)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn timing_and_income_boundaries() {
        assert_eq!(java_round(0.5_f64.next_down()), 0);
        assert_eq!(java_round(0.5), 1);
        assert_eq!(java_round(-0.5), 0);
        assert_eq!(payout(10.0, 50.0, 0.16, 0.5), 9.0);
        assert_eq!(timing(0.0, 20.0, 1), 1);
        assert_eq!(sell_rate(0.5, 1.0, 0.5), 0.75);
        assert_eq!(slot_scale(true, true, 1.0, 0.5), 1.5);
    }
}
