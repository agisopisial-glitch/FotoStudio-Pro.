# FotoStudio Pro+ — Tahap 2 Engine

## Implementasi
- Native image processing diproses dalam beberapa tile/baris dengan worker paralel (maksimal empat worker).
- Pemrosesan tile memakai satu baris halo agar sharpening tetap konsisten di batas tile.
- Menghindari scratch buffer sebesar seluruh foto pada setiap tahap; buffer kerja dibatasi per tile.
- Ekspor native dijalankan melalui executor background agar WebView/UI tidak menunggu proses bitmap.
- Kegagalan karena memori ditangani dengan pesan yang bisa dipahami dan file MediaStore parsial dibersihkan.
- Android hardware acceleration diaktifkan eksplisit untuk WebView/compositing UI.
- Render interaktif dijadwalkan maksimal sekali per frame layar (requestAnimationFrame), sehingga event slider yang rapat digabung; ekspor memakai render sinkron agar hasil tidak stale.

## Batasan yang dinyatakan
- Per-pixel export pipeline pada build ini masih menggunakan CPU multi-core; bukan shader GPU penuh. Hardware acceleration membantu compositing WebView, tetapi tidak berarti semua operasi filter diproses GPU.
- Akselerasi GPU khusus untuk filter foto memerlukan implementasi shader dan validasi runtime per GPU/vendor; tidak diaktifkan dengan library eksternal yang belum lolos uji perangkat.
- Kecepatan, konsumsi RAM, dan stabilitas foto besar tetap perlu diukur di perangkat Android nyata.
