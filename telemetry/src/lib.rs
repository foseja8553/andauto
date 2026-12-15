//! Standard OBD-II mode 01 response parsing and telemetry conversion.

/// Parse a response without guessing a value from an unsupported or incomplete PID.
/// Returns km/h, RPM, absolute kPa, integer percent or packed gear data (A4).
pub fn decode(response: &str, pid: u8) -> Option<i32> {
    if !matches!(
        pid,
        0x0b | 0x33 | 0x0c | 0x0d | 0x11 | 0x49 | 0x4a | 0x4b | 0x5a | 0xa4
    ) {
        return None;
    }
    // ATH0/ATS0 responses: parse each complete line independently. Do not join
    // truncated frames or strip arbitrary text into plausible hexadecimal bytes.
    for line in response.split(['\r', '\n', '>']) {
        let mut bytes = [0u8; 16];
        let mut count = 0;
        let mut high = None;
        let mut valid = true;
        for c in line.bytes().filter(|c| !c.is_ascii_whitespace()) {
            let nibble = match c {
                b'0'..=b'9' => c - b'0',
                b'a'..=b'f' => c - b'a' + 10,
                b'A'..=b'F' => c - b'A' + 10,
                _ => {
                    valid = false;
                    break;
                }
            };
            if let Some(h) = high.take() {
                if count == bytes.len() {
                    valid = false;
                    break;
                }
                bytes[count] = h * 16 + nibble;
                count += 1;
            } else {
                high = Some(nibble);
            }
        }
        let size = match pid {
            0xa4 => 6,
            0x0c => 4,
            _ => 3,
        };
        if !valid || high.is_some() || count < size || bytes[0] != 0x41 || bytes[1] != pid {
            continue;
        }
        let value = i32::from(bytes[2]);
        return Some(match pid {
            0xa4 => {
                // A flags the supported fields. Keep the two readings atomic
                // across JNI: high word = gear, low word = ratio in thousandths.
                // Zero marks an absent field. Never infer direction or PRND.
                let gear = i32::from(bytes[3] >> 4);
                let ratio = i32::from(u16::from_be_bytes([bytes[4], bytes[5]]));
                let mut packed = 0;
                if value & 1 != 0 && (1..=6).contains(&gear) {
                    packed |= gear << 16;
                }
                if value & 2 != 0 && (1..65535).contains(&ratio) {
                    packed |= ratio;
                }
                if packed == 0 && !(value & 1 != 0 && gear == 0) {
                    continue;
                }
                packed
            }
            0x0c => (value * 256 + i32::from(bytes[3])) / 4,
            0x0b | 0x33 if value == 0 => return None,
            0x0b | 0x33 | 0x0d => value,
            _ => value * 100 / 255,
        });
    }
    None
}

#[cfg(target_os = "android")]
#[no_mangle]
pub extern "system" fn Java_com_torquescope_MainActivity_decodeObd(
    mut env: jni::JNIEnv,
    _class: jni::objects::JClass,
    response: jni::objects::JString,
    pid: jni::sys::jint,
) -> jni::sys::jint {
    let response: String = match env.get_string(&response) {
        Ok(s) => s.into(),
        Err(_) => return -1,
    };
    u8::try_from(pid)
        .ok()
        .and_then(|p| decode(&response, p))
        .unwrap_or(-1)
}

#[cfg(test)]
mod tests {
    use super::decode;
    #[test]
    fn decodes_standard_values_and_echo() {
        assert_eq!(decode("010C\r41 0C 1A F8\r>", 0x0c), Some(1726));
        assert_eq!(decode("41 0D 64", 0x0d), Some(100));
        assert_eq!(decode("41 49 FF", 0x49), Some(100));
        assert_eq!(decode("41 11 80", 0x11), Some(50));
    }
    #[test]
    fn never_combines_frames_or_accepts_garbage() {
        for bad in [
            "410C1A\rF8",
            "x410D64",
            "0410D64",
            "410D6",
            "410D64garbage",
            "410D6Z",
        ] {
            assert_eq!(decode(bad, 0x0d), None);
        }
        assert_eq!(decode("410C1A\rF8", 0x0c), None);
        assert_eq!(decode("SEARCHING...\r410D64\r>", 0x0d), Some(100));
        assert_eq!(decode("410C1A\r410C1AF8", 0x0c), Some(1726));
        assert_eq!(decode("41 49 00", 0x49), Some(0));
    }
    #[test]
    fn reads_alternative_pedal_positions() {
        assert_eq!(decode("41 4A 00", 0x4a), Some(0));
        assert_eq!(decode("414b80", 0x4b), Some(50));
        assert_eq!(decode("415AFF", 0x5a), Some(100));
        assert_eq!(decode("414980", 0x4a), None);
    }
    #[test]
    fn decodes_absolute_pressure_in_kpa() {
        assert_eq!(decode("41 0B AF", 0x0b), Some(175));
        assert_eq!(decode("413365", 0x33), Some(101));
        assert_eq!(decode("NO DATA", 0x33), None);
        assert_eq!(decode("410B00", 0x0b), None);
        assert_eq!(decode("413300", 0x33), None);
        assert_eq!(decode("410B65", 0x33), None);
    }
    #[test]
    fn decodes_j116_gear_and_ratio_independently() {
        assert_eq!(decode("41 A4 03 4F 03 E8", 0xa4), Some((4 << 16) | 1000));
        assert_eq!(decode("41A40160FFFF", 0xa4), Some(6 << 16));
        assert_eq!(decode("41A402501032", 0xa4), Some(4146));
        assert_eq!(decode("41A401000000", 0xa4), Some(0));
        assert_eq!(decode("41A4037002BC", 0xa4), Some(700));
        for bad in [
            "41A401700000",
            "41A40340",
            "41A4004003E8",
            "41A40200FFFF",
            "NO DATA",
        ] {
            assert_eq!(decode(bad, 0xa4), None);
        }
    }
    #[test]
    fn rejects_absent_incomplete_and_unknown() {
        assert_eq!(decode("NO DATA", 0x49), None);
        assert_eq!(decode("41 0C 1A", 0x0c), None);
        assert_eq!(decode("41 49 7F", 0x11), None);
        assert_eq!(decode("41 FF 7F", 0xff), None);
    }
}
