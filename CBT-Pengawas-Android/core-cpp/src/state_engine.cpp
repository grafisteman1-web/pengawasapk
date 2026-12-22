#include "state_engine.hpp"
#include "mini_json.hpp"
#include <sstream>
#include <vector>

namespace cbt {

StateEngine& StateEngine::instance() {
    static StateEngine eng;
    return eng;
}

void StateEngine::reset() {
    std::lock_guard<std::mutex> lock(mtx_);
    initialized_ = false;
    clock_offset_ms_ = 0;
    last_token_.clear();
    last_pending_swaps_ = 0;
    last_duty_key_.clear();
    consecutive_net_errors_ = 0;
    net_disconnect_alerted_ = false;
    prev_sessions_.clear();
}

int64_t StateEngine::calibrated_now_ms(int64_t local_now_ms) const {
    std::lock_guard<std::mutex> lock(mtx_);
    return local_now_ms + clock_offset_ms_;
}

std::string StateEngine::engine_info() const {
    return "CBT-Pengawas Native C++17 Engine v1.0 (Diff-Alarm + Harmonic Bell Synth)";
}

std::string StateEngine::report_network_error(const std::string& detail) {
    std::lock_guard<std::mutex> lock(mtx_);
    consecutive_net_errors_++;

    bool should_ring = false;
    int level = 0;
    std::string title;
    std::string msg;

    if (consecutive_net_errors_ >= 2 && !net_disconnect_alerted_) {
        net_disconnect_alerted_ = true;
        should_ring = true;
        level = static_cast<int>(BellLevel::Critical);
        title = "Koneksi Server Terputus!";
        msg = detail.empty() ? "Tidak dapat terhubung ke server ExamBrow. Periksa Wi-Fi/LAN." : detail;
    }

    std::ostringstream oss;
    oss << "{"
        << "\"alarmLevel\":" << level << ","
        << "\"shouldRing\":" << (should_ring ? "true" : "false") << ","
        << "\"category\":\"NETWORK\","
        << "\"title\":\"" << MiniJsonParser::escape(title) << "\","
        << "\"message\":\"" << MiniJsonParser::escape(msg) << "\""
        << "}";
    return oss.str();
}

std::string StateEngine::analyze_live_json(const std::string& live_json, int64_t local_now_ms) {
    std::lock_guard<std::mutex> lock(mtx_);

    JsonValue root;
    if (!MiniJsonParser::parse(live_json, root) || !root.is_object()) {
        return "{\"ok\":false,\"alarmLevel\":0,\"shouldRing\":false}";
    }

    consecutive_net_errors_ = 0;
    net_disconnect_alerted_ = false;

    const int64_t server_epoch = root.get("serverEpochMs").as_int64(0);
    if (server_epoch > 0 && local_now_ms > 0) {
        clock_offset_ms_ = server_epoch - local_now_ms;
    }

    const bool has_changed = root.has("changed") ? root.get("changed").as_bool(true) : true;
    const std::string cur_token = root.get("tokenInfo").get("token").as_string("");
    const int cur_swaps = root.get("pendingSwapIncomingCount").as_int(last_pending_swaps_);

    int alarm_level = 0;
    std::string category = "NONE";
    std::string title;
    std::string message;

    auto promote_alarm = [&](int lvl, const std::string& cat, const std::string& t, const std::string& m) {
        if (lvl > alarm_level) {
            alarm_level = lvl;
            category = cat;
            title = t;
            message = m;
        }
    };

    if (initialized_) {
        if (cur_swaps > last_pending_swaps_) {
            promote_alarm(static_cast<int>(BellLevel::High), "SWAP",
                          "Permintaan Tukar Ruang Masuk!",
                          "Ada " + std::to_string(cur_swaps) + " permintaan tukar/oper tugas menunggu persetujuan Anda.");
        }
        if (!cur_token.empty() && !last_token_.empty() && cur_token != last_token_) {
            promote_alarm(static_cast<int>(BellLevel::Info), "TOKEN",
                          "Token Ujian Berubah!",
                          "Token ujian baru aktif: " + cur_token);
        }
    }

    if (!cur_token.empty()) last_token_ = cur_token;
    last_pending_swaps_ = cur_swaps;

    int cnt_active = 0;
    int cnt_violation = 0;
    int cnt_suspended = 0;
    int cnt_done = 0;

    if (has_changed) {
        const JsonValue& rs = root.get("roomScope");
        if (rs.is_object()) {
            const std::string duty = rs.get("dutyStatus").as_string("");
            const std::string sched_id = rs.get("activeScheduleId").as_string("");
            const std::string room_name = rs.get("namaRuang").as_string("");
            const std::string sesi_name = rs.get("sesi").as_string("");
            const std::string duty_key = duty + "|" + sched_id;

            if (initialized_ && !last_duty_key_.empty() && duty_key != last_duty_key_ && rs.get("restricted").as_bool(false)) {
                if (duty == "ALL_DONE") {
                    promote_alarm(static_cast<int>(BellLevel::High), "SCHEDULE",
                                  "Jadwal Mengawas Selesai",
                                  "Waktu sesi ujian berakhir. Silakan cetak Daftar Hadir & Berita Acara.");
                } else if (duty == "WAITING_NEXT") {
                    promote_alarm(static_cast<int>(BellLevel::High), "SCHEDULE",
                                  "Jeda Menuju Sesi Berikutnya",
                                  "Sesi sebelumnya berakhir. Menunggu jadwal ruang berikutnya.");
                } else if (!room_name.empty()) {
                    promote_alarm(static_cast<int>(BellLevel::High), "SCHEDULE",
                                  "Perpindahan Ruang Tugas",
                                  "Aktif di " + room_name + " (" + sesi_name + ").");
                }
            }
            last_duty_key_ = duty_key;
        }

        const JsonValue& sessions = root.get("sessions");
        std::unordered_map<std::string, SessionSnap> next_sessions;

        std::vector<std::string> crit_events;
        std::vector<std::string> info_events;

        if (sessions.is_array()) {
            for (const auto& s : sessions.arr_val) {
                std::string key = s.get("key").as_string("");
                if (key.empty()) {
                    key = s.get("nisn").as_string("") + "::" + s.get("examId").as_string("");
                }
                const std::string nama = s.get("nama").as_string(s.get("nisn").as_string("Peserta"));
                const std::string status = s.get("status").as_string("");
                const int viol = s.get("violations").as_int(0);

                if (status == "UJIAN" || status == "ALLOWED_RESUME") cnt_active++;
                if (status == "AWAY" || viol > 0) cnt_violation++;
                if (status == "SUSPENDED") cnt_suspended++;
                if (status == "SELESAI") cnt_done++;

                if (initialized_) {
                    auto it = prev_sessions_.find(key);
                    if (it == prev_sessions_.end()) {
                        if (status == "SUSPENDED") {
                            crit_events.push_back(nama + " terkunci pelanggaran!");
                        } else if (status == "AWAY") {
                            crit_events.push_back(nama + " keluar dari layar ujian!");
                        } else if (status == "UJIAN") {
                            info_events.push_back(nama + " mulai ujian");
                        } else if (status == "SELESAI") {
                            info_events.push_back(nama + " selesai ujian");
                        }
                    } else {
                        const auto& prev = it->second;
                        if (status == "SUSPENDED" && prev.status != "SUSPENDED") {
                            crit_events.push_back(nama + " DIKELUARKAN / TERKUNCI!");
                        } else if (status == "AWAY" && prev.status != "AWAY") {
                            crit_events.push_back(nama + " terdeteksi di luar web!");
                        } else if (viol > prev.violations) {
                            crit_events.push_back(nama + " pelanggaran ke-" + std::to_string(viol));
                        } else if (status != prev.status) {
                            if (status == "SELESAI") {
                                info_events.push_back(nama + " menyelesaikan ujian");
                            } else if (status == "ALLOWED_RESUME") {
                                info_events.push_back(nama + " diizinkan lanjut");
                            } else if (status == "CANCELLED_SUSULAN") {
                                info_events.push_back(nama + " dibatalkan (susulan)");
                            }
                        }
                    }
                }

                next_sessions[key] = SessionSnap{ nama, status, viol };
            }
        }

        if (initialized_) {
            if (!crit_events.empty()) {
                std::string m = crit_events.size() == 1
                    ? crit_events[0]
                    : (crit_events[0] + " (+" + std::to_string(crit_events.size() - 1) + " pelanggaran lain)");
                promote_alarm(static_cast<int>(BellLevel::Critical), "VIOLATION",
                              "ALARM PELANGGARAN UJIAN!", m);
            } else if (!info_events.empty()) {
                std::string m = info_events.size() == 1
                    ? info_events[0]
                    : (std::to_string(info_events.size()) + " perubahan status peserta (" + info_events[0] + ")");
                promote_alarm(static_cast<int>(BellLevel::Info), "STATUS",
                              "Update Aktivitas Peserta", m);
            }
        }

        prev_sessions_ = std::move(next_sessions);
        initialized_ = true;
    }

    std::ostringstream oss;
    oss << "{"
        << "\"ok\":true,"
        << "\"changed\":" << (has_changed ? "true" : "false") << ","
        << "\"alarmLevel\":" << alarm_level << ","
        << "\"shouldRing\":" << (alarm_level > 0 ? "true" : "false") << ","
        << "\"category\":\"" << MiniJsonParser::escape(category) << "\","
        << "\"title\":\"" << MiniJsonParser::escape(title) << "\","
        << "\"message\":\"" << MiniJsonParser::escape(message) << "\","
        << "\"clockOffsetMs\":" << clock_offset_ms_ << ","
        << "\"stats\":{"
            << "\"active\":" << cnt_active << ","
            << "\"violation\":" << cnt_violation << ","
            << "\"suspended\":" << cnt_suspended << ","
            << "\"done\":" << cnt_done
        << "}"
        << "}";
    return oss.str();
}

} // namespace cbt