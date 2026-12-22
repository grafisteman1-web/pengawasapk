# CBT-Pengawas Android Native (C++17 Core)

Aplikasi Android Full Native untuk Pengawas Ruang Ujian CBT yang terhubung langsung ke server ExamBrow (100% kompatibel dengan protokol pengawas.html), dilengkapi Engine C++17 dan Synthesizer Suara Lonceng Real-Time di latar belakang.

## Fitur Utama
- Core Engine C++17 (core-cpp/):
  - Parser JSON ringan tanpa dependensi eksternal (mini_json.hpp).
  - State Diff Engine: Mendeteksi otomatis pelanggaran (SUSPENDED, AWAY, kenaikan violations), permintaan Tukar Jadwal baru, pergantian ruang/sesi otomatis, rotasi Token, dan status koneksi terputus.
  - Synthesizer Audio Lonceng Logam Real-Time (bell_synth.cpp): Menghasilkan 3 pola suara lonceng (Darurat 3x, Penting 2x Ding-Dong, Info 1x Chime) secara matematis tanpa file audio eksternal.
  - Kalibrasi Jam Server: Countdown sesi & token akurat ke detik ke-0.
- Background Foreground Service: Polling tiap 3 detik & lonceng tetap berbunyi meski layar HP mati / aplikasi di-minimize (mendukung mode Tembus Silent untuk darurat).
- 3 Modul Lengkap:
  1. Dashboard Pengawas Live (Token, Ruang Bertugas, Statistik, Filter, Aksi Siswa & Purge Residu).
  2. Daftar Hadir & Berita Acara + Cetak PDF A4/F4.
  3. Tukar Ruang & Sesi Antar-Pengawas (P2P).

## Cara Build APK Otomatis di GitHub
1. Upload seluruh folder ini ke repositori GitHub Anda.
2. Pastikan branding/ico.png dan branding/splash.png sudah ada di repositori.
3. Buka tab Actions di GitHub -> workflow Build CBT-Pengawas APK berjalan otomatis.
4. Setelah selesai (~2-3 menit), unduh CBT-Pengawas-APK di bagian Artifacts.