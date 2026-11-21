# Bottom Instrument: label dan nilai mengikuti source

Tanggal: 10 November 2026.

Pemilihan source pada Bottom Instrument sekarang menyimpan label source, field code, AVL/IO ID dan satuan source secara bersamaan. Fallback konfigurasi lama dihapus ketika source baru dipilih, termasuk ketika pilihan dikosongkan. Pemilihan source untuk gauge lain tidak diubah.

Nilai bottom card dicari dengan pasangan field code + AVL/IO ID yang sama persis. Source core tanpa AVL ID tidak dialihkan ke varian IO. Ketika source terpilih tidak tersedia atau ambigu, nilainya tidak diganti dengan source lain. Label card memakai label parameter aktual ketika parameter tersebut tersedia, atau label source yang tersimpan ketika belum tersedia. Retensi nilai terakhir dari source yang sama tetap memakai cache telemetry existing.

Perubahan terbatas pada:
- `web-react/src/features/telemetry/device/device-workspace/tabs/telemetry/utils/bottom-instruments.ts`
- pemakaian resolver bottom card pada `tabs/telemetry/pages/telemetry-workspace-tab.tsx`
- pemilihan source bottom dan selector ketat pada `tabs/configuration/data-source/pages/data-source-display-tab.tsx`
- regression tests pada `web-react/tests/workspace-layout-pagination.test.mjs`

Tes frontend: 16 lulus, 0 gagal/skip. Kasus tambahan mencakup perubahan label/satuan/IO/fallback bersama-sama, exact source matching pada field sama dengan IO berbeda, tidak mengambil nilai raw/field lain dengan IO sama, source kosong, core source dan boolean false. Tidak ada perubahan ingestion, parser, database maupun backend pada tugas ini. Tidak dilakukan penyimpanan profil pengguna melalui UI atau klaim verifikasi penerimaan paket fisik baru.

Build akhir `npm run build` lulus (TypeScript + Vite), setelah seluruh perubahan source selesai. Warning ukuran chunk existing masih ada. Log lokal: `web-react/target/bottom-source-20261110-final-build.log`.
