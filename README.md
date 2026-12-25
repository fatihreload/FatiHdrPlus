# FatiHdr+ 0.2
Build: unggah isi folder ini ke root repo GitHub (termasuk .github), buka tab Actions, unduh artifact FatiHdr-APK.
APK release ditandatangani kunci tetap dari secret KEYSTORE_BASE64 dan KEYSTORE_PASSWORD.

Ada: impor, info video, pratinjau sebelum/sesudah, kecerahan/kontras/saturasi, downscale, H.264/H.265, AAC, bitrate, progres, batal, simpan, bagikan. HDR di-tone-map ke SDR (perlu Android 10+).
Belum ada: AI, upscaling, denoise, output HDR, ubah FPS, split-screen, multi-video, FFmpeg, Gradle Wrapper.
Status: belum dikompilasi atau diuji di perangkat.
Baru di 0.10: opsi mempertahankan HDR untuk sumber HDR (tanpa efek warna). Konversi SDR ke HDR belum ada. Baru di 0.8: preset pribadi dan info kemampuan HP. Baru di 0.7: upscaling 1440p/2160p tanpa AI (menggantikan catatan "Belum ada: upscaling"). Baru di 0.6: banyak video sekaligus, penurunan FPS (menggantikan catatan "Belum ada: ubah FPS, multi-video"). Baru di 0.5: split-screen dengan slider (menggantikan catatan "Belum ada: split-screen"), perbaikan pratinjau saat dijeda. Baru di 0.4: Color Studio dan pengurangan noise ringan (ini menggantikan catatan "Belum ada: denoise"). Baru di 0.2: persentase slider, pratinjau efek langsung, ketajaman, 9:16, preset TikTok/Instagram/YouTube.
Baru di 0.11: navigasi halaman, ikon baru, zoom pratinjau, opsi 90/120 FPS (hanya jika di bawah FPS sumber).
Baru di 0.12: uji AI ESRGAN pada satu potongan frame (belum diterapkan ke ekspor video). Model diunduh saat build.
Baru di 0.13: ketajaman adaptif (halo berkurang) dan pengurangan banding, keduanya di GPU.
