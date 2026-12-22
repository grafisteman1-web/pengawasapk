#include "bell_synth.hpp"
#include <algorithm>
#include <cmath>
#include <fstream>

namespace cbt {

namespace {
constexpr double kPi = 3.14159265358979323846;

void add_bell_strike(std::vector<double>& mix, int sample_rate,
                     double start_sec, double base_freq, double gain, double decay_scale) {
    const int start_idx = static_cast<int>(start_sec * sample_rate);
    const int dur_samples = static_cast<int>(1.15 * sample_rate);
    const int needed = start_idx + dur_samples;
    if (static_cast<int>(mix.size()) < needed) {
        mix.resize(static_cast<size_t>(needed), 0.0);
    }

    struct Partial { double ratio; double amp; double decay; };
    const Partial partials[] = {
        { 1.000, 0.55, 3.8 * decay_scale },
        { 2.000, 0.25, 6.2 * decay_scale },
        { 2.756, 0.14, 9.5 * decay_scale },
        { 4.070, 0.08, 13.0 * decay_scale },
        { 5.404, 0.04, 17.5 * decay_scale }
    };

    const double attack_sec = 0.004;
    for (int i = 0; i < dur_samples; ++i) {
        const double t = static_cast<double>(i) / static_cast<double>(sample_rate);
        const double attack = (t < attack_sec) ? (t / attack_sec) : 1.0;

        double sample = 0.0;
        for (const auto& p : partials) {
            sample += p.amp * std::exp(-p.decay * t) * std::sin(2.0 * kPi * (base_freq * p.ratio) * t);
        }
        mix[static_cast<size_t>(start_idx + i)] += sample * attack * gain;
    }
}
} // namespace

std::vector<int16_t> BellSynthesizer::generate_pcm(BellLevel level, int sample_rate) {
    if (sample_rate < 8000) sample_rate = 44100;
    std::vector<double> mix;

    switch (level) {
        case BellLevel::Critical:
            add_bell_strike(mix, sample_rate, 0.00, 987.77, 0.92, 1.15);
            add_bell_strike(mix, sample_rate, 0.26, 1174.66, 0.95, 1.15);
            add_bell_strike(mix, sample_rate, 0.52, 1318.51, 1.00, 0.90);
            break;

        case BellLevel::High:
            add_bell_strike(mix, sample_rate, 0.00, 783.99, 0.88, 1.05);
            add_bell_strike(mix, sample_rate, 0.34, 587.33, 0.92, 0.85);
            break;

        case BellLevel::Info:
            add_bell_strike(mix, sample_rate, 0.00, 1046.50, 0.72, 1.25);
            break;

        case BellLevel::None:
        default:
            return {};
    }

    double peak = 0.001;
    for (double v : mix) {
        peak = std::max(peak, std::abs(v));
    }
    const double norm = (peak > 0.95) ? (0.95 / peak) : 1.0;

    std::vector<int16_t> out(mix.size());
    for (size_t i = 0; i < mix.size(); ++i) {
        double scaled = std::clamp(mix[i] * norm, -1.0, 1.0);
        out[i] = static_cast<int16_t>(scaled * 32767.0);
    }
    return out;
}

bool BellSynthesizer::write_wav(const std::string& path, const std::vector<int16_t>& pcm, int sample_rate) {
    std::ofstream ofs(path, std::ios::binary);
    if (!ofs) return false;

    const uint32_t data_bytes = static_cast<uint32_t>(pcm.size() * sizeof(int16_t));
    const uint32_t chunk_size = 36 + data_bytes;
    const uint16_t audio_fmt = 1;
    const uint16_t channels = 1;
    const uint32_t sr = static_cast<uint32_t>(sample_rate);
    const uint32_t byte_rate = sr * channels * 2;
    const uint16_t block_align = channels * 2;
    const uint16_t bits_per_sample = 16;

    ofs.write("RIFF", 4);
    ofs.write(reinterpret_cast<const char*>(&chunk_size), 4);
    ofs.write("WAVE", 4);
    ofs.write("fmt ", 4);
    const uint32_t sub1 = 16;
    ofs.write(reinterpret_cast<const char*>(&sub1), 4);
    ofs.write(reinterpret_cast<const char*>(&audio_fmt), 2);
    ofs.write(reinterpret_cast<const char*>(&channels), 2);
    ofs.write(reinterpret_cast<const char*>(&sr), 4);
    ofs.write(reinterpret_cast<const char*>(&byte_rate), 4);
    ofs.write(reinterpret_cast<const char*>(&block_align), 2);
    ofs.write(reinterpret_cast<const char*>(&bits_per_sample), 2);
    ofs.write("data", 4);
    ofs.write(reinterpret_cast<const char*>(&data_bytes), 4);
    ofs.write(reinterpret_cast<const char*>(pcm.data()), data_bytes);
    return static_cast<bool>(ofs);
}

} // namespace cbt