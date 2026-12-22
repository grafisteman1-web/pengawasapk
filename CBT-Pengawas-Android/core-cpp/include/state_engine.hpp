#pragma once
#include "bell_synth.hpp"
#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>

namespace cbt {

struct SessionSnap {
    std::string nama;
    std::string status;
    int violations = 0;
};

class StateEngine {
public:
    static StateEngine& instance();

    void reset();
    std::string analyze_live_json(const std::string& live_json, int64_t local_now_ms);
    std::string report_network_error(const std::string& detail);
    int64_t calibrated_now_ms(int64_t local_now_ms) const;
    std::string engine_info() const;

private:
    StateEngine() = default;

    mutable std::mutex mtx_;
    bool initialized_ = false;
    int64_t clock_offset_ms_ = 0;
    std::string last_token_;
    int last_pending_swaps_ = 0;
    std::string last_duty_key_;
    int consecutive_net_errors_ = 0;
    bool net_disconnect_alerted_ = false;
    std::unordered_map<std::string, SessionSnap> prev_sessions_;
};

} // namespace cbt