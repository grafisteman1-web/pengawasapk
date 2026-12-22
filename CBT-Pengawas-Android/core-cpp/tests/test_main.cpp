#include <iostream>
#include "bell_synth.hpp"
#include "state_engine.hpp"

int main() {
    auto& eng = cbt::StateEngine::instance();
    std::cout << eng.engine_info() << "\n\n";

    std::string poll1 = R"({
        "changed": true,
        "serverEpochMs": 1766370000000,
        "tokenInfo": {"token": "ABC123", "rotateMinutes": 15, "nextRotateInSec": 900},
        "pendingSwapIncomingCount": 0,
        "sessions": [
            {"key": "101::ex1", "nisn": "101", "nama": "Budi Santoso", "status": "UJIAN", "violations": 0}
        ]
    })";
    std::cout << "[Poll 1 - Baseline]\n" << eng.analyze_live_json(poll1, 1766370000000) << "\n\n";

    std::string poll2 = R"({
        "changed": true,
        "serverEpochMs": 1766370003000,
        "tokenInfo": {"token": "ABC123", "rotateMinutes": 15, "nextRotateInSec": 897},
        "pendingSwapIncomingCount": 0,
        "sessions": [
            {"key": "101::ex1", "nisn": "101", "nama": "Budi Santoso", "status": "SUSPENDED", "violations": 3}
        ]
    })";
    std::cout << "[Poll 2 - Pelanggaran]\n" << eng.analyze_live_json(poll2, 1766370003000) << "\n\n";

    auto pcmCrit = cbt::BellSynthesizer::generate_pcm(cbt::BellLevel::Critical, 44100);
    auto pcmHigh = cbt::BellSynthesizer::generate_pcm(cbt::BellLevel::High, 44100);
    auto pcmInfo = cbt::BellSynthesizer::generate_pcm(cbt::BellLevel::Info, 44100);

    cbt::BellSynthesizer::write_wav("test_lonceng_darurat.wav", pcmCrit, 44100);
    cbt::BellSynthesizer::write_wav("test_lonceng_penting.wav", pcmHigh, 44100);
    cbt::BellSynthesizer::write_wav("test_lonceng_info.wav", pcmInfo, 44100);

    std::cout << "Berhasil membuat 3 file audio tes WAV di folder build!\n";
    return 0;
}