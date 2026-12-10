//! Kill Aura, written for this engine after the behaviour of Meteor Client's module.
//! Chat commands (never sent to the server): `.killaura`, `.killaura players`, `.killaura animals`.
//! Off by default. It turns the view to the target for the attack only, then puts it back,
//! and uses the normal attack path, so reach, walls and the cooldown work as for a tap.
use super::{Game, Screen};
use horizon_client::text::Text;
use std::sync::atomic::{AtomicBool, Ordering::Relaxed};

static ENABLED: AtomicBool = AtomicBool::new(false);
static PLAYERS: AtomicBool = AtomicBool::new(false);
static ANIMALS: AtomicBool = AtomicBool::new(false);

fn flip(flag: &AtomicBool) -> &'static str {
    if flag.fetch_xor(true, Relaxed) { "OFF" } else { "ON" }
}

impl Game<'_> {
    /// Handles `.killaura ...`; true when the chat line was ours.
    pub(super) fn kill_aura_command(&mut self, message: &str) -> bool {
        let mut words = message.split_whitespace();
        if !matches!(words.next(), Some(".killaura" | ".ka")) {
            return false;
        }
        let reply = match words.next() {
            None => format!("Kill Aura: {}", flip(&ENABLED)),
            Some("players") => format!("Kill Aura players: {}", flip(&PLAYERS)),
            Some("animals") => format!("Kill Aura animals: {}", flip(&ANIMALS)),
            Some(_) => "Usage: .killaura [players|animals]".to_string(),
        };
        self.system_message(Text::literal(reply.as_str()));
        true
    }

    /// Once per game tick: hit the nearest allowed target when the attack is charged.
    pub(super) fn tick_kill_aura(&mut self) {
        if !ENABLED.load(Relaxed)
            || self.screen != Screen::Playing
            || self.title.is_some()
            || self.sleeping.is_some()
            || self.using.is_some()
            || self.spectator()
        {
            return;
        }
        let remote = self.remote.is_some();
        let charge = if remote {
            let speed = self.main_hand_attack_speed();
            self.hand_strength.scale(0.5, speed)
        } else {
            self.attack_strength_scale()
        };
        if charge < 1.0 {
            return;
        }
        let Some(eye) = self.eye_position() else {
            return;
        };
        let (players, animals) = (PLAYERS.load(Relaxed), ANIMALS.load(Relaxed));
        let reach: f64 = self.entity_reach;
        // aim at the middle between feet and eyes; nearest first
        let mut targets: Vec<(f64, usize, [f64; 3])> = Vec::new();
        for (i, m) in self.mobs.iter().enumerate() {
            let player = m.kind.id.trim_start_matches("minecraft:") == "player";
            let allowed = if player {
                players
            } else {
                m.hostile() || (animals && m.kind.category == "creature")
            };
            if !allowed || m.removed || !m.alive() || (!player && m.custom_name.is_some()) {
                continue;
            }
            let d = [
                m.position.x - eye[0],
                (m.position.y + m.eye_y()) / 2.0 - eye[1],
                m.position.z - eye[2],
            ];
            let length = (d[0] * d[0] + d[1] * d[1] + d[2] * d[2]).sqrt();
            if length > 0.001 && length < reach + 1.0 {
                targets.push((length, i, [d[0] / length, d[1] / length, d[2] / length]));
            }
        }
        targets.sort_by(|a, b| a.0.total_cmp(&b.0));

        let view = (self.yaw, self.pitch);
        // a held finger would otherwise steer the pick (MCPE style controls)
        #[cfg(target_os = "android")]
        let touch = (self.pad.touch.aim.take(), self.pad.touch_aim.take());
        for (_, index, dir) in targets {
            self.yaw = (-dir[0]).atan2(dir[2]).to_degrees() as f32;
            self.pitch = (-dir[1]).asin().to_degrees() as f32;
            // only attack when the pick really lands on this target, with no block in the way
            let clear = self
                .mob_hit()
                .is_some_and(|(hit, distance)| hit == index && self.before_block(distance));
            if clear {
                if remote {
                    self.remote_start_attack();
                } else {
                    self.attack();
                }
                break;
            }
        }
        (self.yaw, self.pitch) = view;
        #[cfg(target_os = "android")]
        {
            self.pad.touch.aim = touch.0;
            self.pad.touch_aim = touch.1;
        }
    }
}
