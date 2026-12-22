#pragma once
#include <cstdint>
#include <string>
#include <vector>

namespace cbt {

enum class BellLevel : int {
    None = 0,
    Info = 1,
    High = 2,
    Critical = 3
};

class BellSynthesizer {
public:
    static std::vector<int16_t> generate_pcm(BellLevel level, int sample_rate = 44100);
    static bool write_wav(const std::string& path, const std::vector<int16_t>& pcm, int sample_rate = 44100);
};

} // namespace cbt