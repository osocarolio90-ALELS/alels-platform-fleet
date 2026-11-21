# Device Workspace: Data Received dan retensi telemetry

Tanggal: 9 November 2026.

## Perubahan

- Data Received menjadi tab tersendiri tepat di kanan Telemetry. Entry page dan panel berada di `web-react/src/features/telemetry/device/device-workspace/tabs/data-received/`.
- Enam file BLE existing (API, komponen, tipe dan utility) dipindahkan dari `tabs/telemetry/` ke `tabs/data-received/`, tanpa mengubah isi atau decoder BLE. Urutan grup, tabel parsed BLE, kartu dan paging tetap dipertahankan.
- Telemetry menampilkan cluster instrumen/peta dan kolom informasi kanan. Pada viewport desktop minimal 1024 x 640 CSS pixels, tinggi mengikuti viewport dan Recent Events menggulir di dalam area sendiri dengan batas bawah sejajar cluster. Pada layar pendek jarak panel informasi dirapatkan. Layar lebih kecil tetap memakai alur responsif agar konten dapat dijangkau.
- Query telemetry menggunakan satu hook `tabs/telemetry/hooks/use-workspace-telemetry.ts` untuk header, Telemetry, Data Received dan pemilih konfigurasi. Penggabungan snapshot berada di `utils/telemetry-snapshot.ts`, sehingga nilai terakhir bertahan pada cache query perangkat saat berpindah tab, bukan ref lokal yang hilang saat unmount.
- Field yang tidak hadir/null/placeholder tidak menghapus nilai sebelumnya. Nilai valid 0, false/OFF dan perubahan baru tetap memperbarui tampilan. Field normalized dari satu AVL ID dipertahankan sendiri-sendiri. Device ID dan IMEI harus sama untuk penggabungan. Status koneksi aktual dan metadata paket terbaru tetap diperbarui.
- Formatter angka, satuan, protokol dan waktu dipakai bersama melalui `utils/telemetry-value.ts`. Konversi sah bernilai nol tetap ditampilkan sebagai nol.

## Verifikasi

- `npm run typecheck`: lulus.
- `npm run build`: lulus, termasuk TypeScript dan Vite. Warning ukuran chunk existing masih ada.
- `node --test tests/telemetry-snapshot.test.mjs`: 8 tes lulus, 0 gagal/skip. Meliputi paket BLE 548/10500 tanpa general IO, placeholder, zero/OFF, normalized fields dengan IO sama, posisi/status GNSS, isolasi receiver, cold cache, pergantian observer/tab serta formatter.
- Chrome pada aplikasi aktual localhost:5173: tab Data Received di kanan Telemetry, general data dan kartu EyeBeacon berhasil dibuka. Setelah kembali ke Telemetry, instrumen tetap menampilkan data.
- Tampilan aktual diperiksa pada zoom 67% dan 100%, jendela 1366 x 768. Pada 100%, panel kanan dirapatkan sampai seluruh informasi dan area Recent Events terlihat. Batas bawah peta/cluster dan Recent Events sejajar. Scroll pada Recent Events tidak menggulir halaman. Zoom browser dikembalikan ke 67% semula.
- Receiver aktual sedang OFFLINE; pengujian pergantian paket general ke BLE menggunakan regression fixture/query cache, bukan klaim penerimaan paket baru dari perangkat fisik.
- Pratinjau sintetis sementara dihentikan dan lima file bantu di `web-react/target/` dibersihkan. Tidak ada fixture atau mock API pada source produksi.

## Batas dan cakupan

Cache mempertahankan nilai yang benar-benar sudah diterima dalam sesi query. Pada cold cache/reload tanpa nilai sebelumnya, data yang belum pernah diterima tetap tidak diisi dengan nilai buatan. Tidak ditambahkan persistensi browser atau perubahan schema/database. Timestamps tetap berasal dari respons server.

Tidak ada perubahan backend, ingestion, TCP/ACK, Kafka/Direct DB, parser BLE, migration, data registry maupun Trip & Route/Log & Message. Tidak ada dependency baru, commit atau push dalam tugas ini.

File utama yang diubah: `pages/device-workspace-page.tsx`, `device-workspace.css`, `tabs/telemetry/pages/telemetry-workspace-tab.tsx`, dan pemakaian hook query pada `tabs/configuration/data-source/pages/data-source-display-tab.tsx`. Regression test disimpan di `web-react/tests/telemetry-snapshot.test.mjs`.
