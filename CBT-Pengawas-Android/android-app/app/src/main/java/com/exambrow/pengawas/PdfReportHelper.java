package com.exambrow.pengawas;

import android.content.Context;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class PdfReportHelper {
    private static WebView activePrintWebView;

    public static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    public static void printBeritaAcaraPdf(Context ctx, String paperSize, JSONObject kop, JSONObject meta,
                                           String roomName, String mapelName, JSONArray rows) {
        String html = buildFormalHtml(kop, meta, roomName, mapelName, rows);
        WebView wv = new WebView(ctx);
        activePrintWebView = wv;
        wv.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                PrintManager pm = (PrintManager) ctx.getSystemService(Context.PRINT_SERVICE);
                if (pm == null) return;
                String jobName = "Berita_Acara_" + roomName.replaceAll("[^a-zA-Z0-9]", "_");
                PrintDocumentAdapter adapter = view.createPrintDocumentAdapter(jobName);
                PrintAttributes.MediaSize media = "F4".equalsIgnoreCase(paperSize)
                        ? new PrintAttributes.MediaSize("F4_FOLIO", "F4 (215x330 mm)", 8465, 12992)
                        : PrintAttributes.MediaSize.ISO_A4;
                PrintAttributes attrs = new PrintAttributes.Builder()
                        .setMediaSize(media)
                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .build();
                pm.print(jobName, adapter, attrs);
            }
        });
        wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
    }

    private static String buildFormalHtml(JSONObject kop, JSONObject meta, String roomName, String mapelName, JSONArray rows) {
        String b1 = kop.optString("baris1", "PEMERINTAH PROVINSI JAWA BARAT");
        String b2 = kop.optString("baris2", "DINAS PENDIDIKAN");
        String sek = kop.optString("sekolah", "SMA NEGERI 1 TAMANSARI");
        String alm = kop.optString("alamat", "Jl. Raya Tamansari, Kabupaten Bogor, Jawa Barat");

        String keg = meta.optString("kegiatan", "ASESMEN SUMATIF AKHIR SEMESTER");
        String ta = meta.optString("tahunAjaran", "2026 / 2027");
        String kota = meta.optString("kota", "Bogor");
        String tgl = meta.optString("tanggal", new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()));
        String sesi = meta.optString("sesi", "Sesi 1");
        String jm = meta.optString("jamMulai", "07:30");
        String js = meta.optString("jamSelesai", "09:00");
        int dur = meta.optInt("durasiMenit", 90);
        String p1 = meta.optString("pengawas1Nama", "Pengawas Ruang");
        String p1Nip = meta.optString("pengawas1Nip", "-");
        String p2 = meta.optString("pengawas2Nama", "");
        String p2Nip = meta.optString("pengawas2Nip", "-");
        String cat = meta.optString("catatan", "Pelaksanaan ujian berlangsung tertib, aman, dan lancar.");

        int total = rows.length();
        int hadir = 0;
        StringBuilder absenRowsHtml = new StringBuilder();
        StringBuilder allRowsHtml = new StringBuilder();
        int absNo = 0;

        for (int i = 0; i < total; i++) {
            JSONObject r = rows.optJSONObject(i);
            if (r == null) continue;
            boolean pres = r.optBoolean("present", false);
            if (pres) hadir++;
            else {
                absNo++;
                absenRowsHtml.append("<tr><td style='text-align:center'>").append(absNo)
                        .append("</td><td style='text-align:center'>").append(esc(r.optString("nisn")))
                        .append("</td><td>").append(esc(r.optString("nama")))
                        .append("</td><td style='text-align:center'>").append(esc(r.optString("kelas")))
                        .append("</td><td>").append(esc(r.optString("note", "Tidak Hadir")))
                        .append("</td></tr>");
            }
            int kursi = r.optInt("seatNumber", 0);
            allRowsHtml.append("<tr><td style='text-align:center'>").append(i + 1)
                    .append("</td><td style='text-align:center'>").append(kursi > 0 ? String.format(Locale.US, "%02d", kursi) : "-")
                    .append("</td><td style='text-align:center'>").append(esc(r.optString("nisn")))
                    .append("</td><td>").append(esc(r.optString("nama")))
                    .append("</td><td style='text-align:center'>").append(esc(r.optString("kelas")))
                    .append("</td><td style='text-align:center;font-weight:bold'>").append(pres ? "Hadir (CBT)" : "Tidak Hadir")
                    .append("</td><td>").append(esc(r.optString("note", pres ? r.optString("cbtLabel") : "Tidak Hadir")))
                    .append("</td></tr>");
        }
        int absen = total - hadir;

        String kopHtml = "<div class='kop'>"
                + "<div class='k1'>" + esc(b1) + "</div>"
                + "<div class='k1'>" + esc(b2) + "</div>"
                + "<div class='k2'>" + esc(sek) + "</div>"
                + "<div class='k3'>" + esc(alm) + "</div>"
                + "</div>";

        String absTable = (absen == 0)
                ? "<p><i>Nihil (Seluruh peserta hadir mengikuti asesmen berbasis komputer).</i></p>"
                : "<table class='tbl'><thead><tr><th>No</th><th>NISN</th><th>Nama Peserta</th><th>Kelas</th><th>Keterangan</th></tr></thead><tbody>"
                  + absenRowsHtml + "</tbody></table>";

        String signHtml = p2.isEmpty()
                ? "<div class='sign'><div></div><div>" + esc(kota) + ", " + esc(tgl) + "<br>Pengawas Ruang,<div class='sp'></div><b><u>" + esc(p1) + "</u></b><br>NIP. " + esc(p1Nip) + "</div></div>"
                : "<div class='sign'><div>Pengawas Ruang II,<div class='sp'></div><b><u>" + esc(p2) + "</u></b><br>NIP. " + esc(p2Nip) + "</div>"
                  + "<div>" + esc(kota) + ", " + esc(tgl) + "<br>Pengawas Ruang I,<div class='sp'></div><b><u>" + esc(p1) + "</u></b><br>NIP. " + esc(p1Nip) + "</div></div>";

        return "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
                + "@page{margin:12mm;} body{font-family:'Times New Roman',serif;color:#000;font-size:11pt;line-height:1.45;}"
                + ".kop{text-align:center;border-bottom:3px double #000;padding-bottom:6px;margin-bottom:12px;}"
                + ".k1{font-size:11.5pt;font-weight:bold;text-transform:uppercase;}"
                + ".k2{font-size:14.5pt;font-weight:900;text-transform:uppercase;}"
                + ".k3{font-size:9.5pt;font-style:italic;}"
                + ".ttl{text-align:center;font-size:13pt;font-weight:bold;text-decoration:underline;margin-top:6px;}"
                + ".sub{text-align:center;font-size:10.5pt;font-weight:bold;margin-bottom:12px;}"
                + ".info{width:100%;border-collapse:collapse;margin:6px 0 10px;} .info td{padding:2px 4px;vertical-align:top;}"
                + ".tbl{width:100%;border-collapse:collapse;margin:6px 0 10px;font-size:9.8pt;}"
                + ".tbl th,.tbl td{border:1px solid #000;padding:4px 6px;} .tbl th{background:#f1f5f9;text-align:center;}"
                + ".box{border:1px solid #000;padding:8px;min-height:48px;margin:4px 0 12px;white-space:pre-wrap;}"
                + ".sign{display:grid;grid-template-columns:1fr 1fr;gap:20px;text-align:center;margin-top:18px;} .sp{height:56px;}"
                + ".pb{page-break-before:always;}"
                + "</style></head><body>"
                + kopHtml
                + "<div class='ttl'>BERITA ACARA PELAKSANAAN ASESMEN BERBASIS KOMPUTER</div>"
                + "<div class='sub'>" + esc(keg) + " &bull; TAHUN PELAJARAN " + esc(ta) + "</div>"
                + "<p style='text-align:justify'>Pada tanggal <b>" + esc(tgl) + "</b> telah diselenggarakan kegiatan <b>" + esc(keg) + "</b> berbasis komputer (CBT) pukul <b>" + esc(jm) + "-" + esc(js) + " WIB</b> (durasi <b>" + dur + " menit</b>) dengan rincian:</p>"
                + "<table class='info'>"
                + "<tr><td style='width:185px'>1. Ruang Ujian</td><td style='width:12px'>:</td><td><b>" + esc(roomName) + "</b></td></tr>"
                + "<tr><td>2. Sesi / Waktu</td><td>:</td><td>" + esc(sesi) + " (" + esc(jm) + "-" + esc(js) + " &bull; " + dur + " Menit)</td></tr>"
                + "<tr><td>3. Mata Pelajaran</td><td>:</td><td><b>" + esc(mapelName) + "</b></td></tr>"
                + "<tr><td>4. Jumlah Peserta Seharusnya</td><td>:</td><td><b>" + total + "</b> orang</td></tr>"
                + "<tr><td>5. Jumlah Hadir (CBT)</td><td>:</td><td><b>" + hadir + "</b> orang</td></tr>"
                + "<tr><td>6. Jumlah Tidak Hadir</td><td>:</td><td><b>" + absen + "</b> orang</td></tr>"
                + "</table>"
                + "<b>Daftar Peserta Tidak Hadir / Dibatalkan:</b>" + absTable
                + "<b>Catatan Kejadian Selama Pelaksanaan Ujian:</b><div class='box'>" + esc(cat) + "</div>"
                + "<p>Demikian Berita Acara ini dibuat dengan sebenarnya untuk dipergunakan sebagaimana mestinya.</p>"
                + signHtml
                + "<div class='pb'></div>"
                + kopHtml
                + "<div class='ttl'>DAFTAR HADIR PESERTA ASESMEN BERBASIS KOMPUTER</div>"
                + "<div class='sub'>" + esc(keg) + " &bull; " + esc(roomName) + " &bull; " + esc(mapelName) + " (" + esc(tgl) + ")</div>"
                + "<table class='tbl'><thead><tr><th>No</th><th>Kursi</th><th>NISN</th><th>Nama Lengkap</th><th>Kelas</th><th>Kehadiran</th><th>Keterangan</th></tr></thead><tbody>"
                + allRowsHtml + "</tbody></table>"
                + signHtml
                + "</body></html>";
    }
}