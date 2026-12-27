# Play release v0.1.0-rc22

Status on 2026-12-27: tagged at `72b0bdf1` (versionCode 10022) and sent for production review for both apps, full
rollout, with the notes and listing text below. Managed publishing is off, so each app goes live when Play approves it.

Before it, production had `v0.1.0-rc20` for Vesper and `v0.1.0-rc15` for Vesper Kids. **Not checked on a real phone, and
no native reader has seen the translations.**

## Release notes ("What's new")

Each block is at most 500 characters. **The translations are machine written and need a native reader.**

### Vesper

<!-- notes:vesper:en-US -->
```text
• Now also in Spanish, Portuguese, Hindi and Indonesian
• New: Pause before opening
• New: Exam mode (social and games off, 9:00–21:00)
• Block Social, Games or Video together
• Strict mode makes a block harder to undo
• Phone calls and the built-in clock are never blocked
• A clear warning and setup help when blocking is off
• Child phones: daily limit, bedtime and extra time (update Vesper Kids too)
• Stats now include crash reports, so we ask again if you said yes
```

<!-- notes:vesper:es-419 -->
```text
• Ahora en español, portugués, hindi e indonesio
• Nuevo: Pausa antes de abrir
• Nuevo: Modo examen (sin redes ni juegos, 9–21 h)
• Bloquea juntos Redes sociales, Juegos o Video
• Modo estricto: cuesta más deshacer un bloqueo
• El teléfono y el reloj del sistema no se bloquean
• Aviso y ayuda si el bloqueo está desactivado
• Teléfonos de hijos: límite diario, hora de dormir y tiempo extra (actualiza Vesper Kids)
• Las estadísticas incluyen informes de fallas: si aceptaste, preguntamos de nuevo
```

<!-- notes:vesper:pt-BR -->
```text
• Agora em português, espanhol, hindi e indonésio
• Novo: Pausa antes de abrir
• Novo: Modo prova (sem redes e jogos, 9h–21h)
• Bloqueie juntos Redes sociais, Jogos ou Vídeo
• Modo rigoroso: fica mais difícil desfazer um bloqueio
• O telefone e o relógio nativo não são bloqueados
• Aviso e ajuda com o bloqueio desativado
• Celulares dos filhos: limite diário, hora de dormir e tempo extra (atualize o Vesper Kids)
• As estatísticas incluem relatórios de falhas: se você aceitou, perguntamos de novo
```

<!-- notes:vesper:hi-IN -->
```text
• अब हिन्दी, स्पैनिश, पुर्तगाली और इंडोनेशियाई में भी
• नया: खोलने से पहले पॉज़
• नया: परीक्षा मोड (9:00–21:00 सोशल और गेम बंद)
• सोशल, गेम या वीडियो को एक साथ ब्लॉक करें
• सख्त मोड: ब्लॉक हटाना मुश्किल बनाएँ
• फ़ोन कॉल और फ़ोन की अपनी घड़ी कभी ब्लॉक नहीं होती
• ब्लॉक करना बंद हो तो चेतावनी और सेटअप में मदद
• बच्चे का फ़ोन: रोज़ की लिमिट, सोने का समय और अतिरिक्त समय (Vesper Kids भी अपडेट करें)
• आँकड़ों में अब क्रैश रिपोर्ट भी: आपने हाँ कहा था तो हम फिर पूछेंगे
```

<!-- notes:vesper:id -->
```text
• Kini juga dalam bahasa Indonesia, Spanyol, Portugis, dan Hindi
• Baru: Jeda sebelum membuka
• Baru: Mode ujian (sosial dan game terkunci, 9.00–21.00)
• Blokir Sosial, Game, atau Video sekaligus
• Mode ketat: blokir lebih sulit dibatalkan
• Telepon dan jam bawaan tidak pernah diblokir
• Peringatan dan bantuan jika pemblokiran mati
• Ponsel anak: batas harian, waktu tidur, dan waktu tambahan (perbarui juga Vesper Kids)
• Statistik kini memuat laporan error; yang setuju ditanya lagi
```

### Vesper Kids

<!-- notes:kids:en-US -->
```text
• Now also in Spanish, Portuguese, Hindi and Indonesian
• Parents can set a daily screen time limit and a bedtime, and give extra time
• Your home screen shows the limit, the time left and bedtime
• Phone calls and the built-in clock are never blocked
Parents: update Vesper on your phone too.
```

<!-- notes:kids:es-419 -->
```text
• Ahora también en español, portugués, hindi e indonesio
• Los padres pueden fijar un límite diario y una hora de dormir, y dar tiempo extra
• La pantalla de inicio muestra el límite, el tiempo restante y la hora de dormir
• El teléfono y el reloj del sistema no se bloquean
Padres: actualicen también Vesper en su teléfono.
```

<!-- notes:kids:pt-BR -->
```text
• Agora também em português, espanhol, hindi e indonésio
• Os pais podem definir um limite diário e um horário de dormir, e dar tempo extra
• A tela inicial mostra o limite, o tempo restante e a hora de dormir
• O telefone e o relógio nativo não são bloqueados
Pais: atualizem também o Vesper no celular de vocês.
```

<!-- notes:kids:hi-IN -->
```text
• अब हिन्दी, स्पैनिश, पुर्तगाली और इंडोनेशियाई में भी
• माता-पिता रोज़ की लिमिट और सोने का समय तय कर सकते हैं, और अतिरिक्त समय दे सकते हैं
• होम स्क्रीन पर लिमिट, बचा हुआ समय और सोने का समय दिखता है
• फ़ोन कॉल और फ़ोन की अपनी घड़ी कभी ब्लॉक नहीं होती
माता-पिता: अपने फ़ोन पर Vesper भी अपडेट करें।
```

<!-- notes:kids:id -->
```text
• Kini juga dalam bahasa Indonesia, Spanyol, Portugis, dan Hindi
• Orang tua bisa mengatur batas harian dan waktu tidur, serta memberi waktu tambahan
• Layar beranda menampilkan batas, sisa waktu, dan waktu tidur
• Telepon dan jam bawaan tidak pernah diblokir
Orang tua: perbarui juga Vesper di ponselmu.
```

## Only the owner can do

1. **Publishing overview first.** Pushing any `v*` tag uploads from CI and also **sends saved, unsent Play Console
   changes for review**, so open Publishing overview before every tag. The `v0.1.0-rc22`
   push sent the Data safety change below this way.
2. **Data safety form, Vesper: sent.** On 2026-12-27 **Crash logs** and **Diagnostics** (under App info and
   performance) were added and sent for review with this release. The record of the answers:

   | Question | Crash logs | Diagnostics |
   |---|---|---|
   | Collected | Yes | Yes |
   | Shared | No | No |
   | Processed ephemerally | No | No |
   | Required, or can users choose | Users can choose | Users can choose |
   | Why collected | Analytics | Analytics |

   No other form row changes for this release (the rating prompt adds none, see `DATA_SAFETY.md`).
   **Vesper Kids: no change.**
3. **Phone checks (still open)** on the release build (details in `docs/qa/pending-manual-checks.md`).
   - **Session 1, one phone** (vivo, Samsung or Xiaomi), updated over rc20 with a few blocks already saved:
     - old blocks are still there, and someone who had said yes to stats is asked again;
     - "Standard engine", with Accessibility off and then on;
     - "Pause before opening" and "App categories", including strict mode's question when a category is removed;
     - "Calls and alarms during a break" (needs a second phone only to place the call);
     - "Translations": language picker, fit at large font, the strict mode sentence can be typed;
     - no pending entry exists for these, so just try them: each strict level and the emergency unlock, the widget,
       the Quick Settings tile, the daily goal and the week view in Insights;
     - Exam mode (no pending entry): the template is first on the Blocks tab, blocks Social and Games from 9:00 to
       21:00 every day and starts on "Wait 30 seconds";
     - rating card (no pending entry): it only shows on a Play install, not a Dev or sideloaded build. It also needs
       an install at least a week old with blocks on three of the last seven days, so it may not appear in this session;
     - last, after clearing the app's storage: "Blocking with no permissions" (the setup warning).
   - **Session 2, two phones** (parent plus Kids, both on the new build):
     - Exam mode is not offered when the block is for the child's phone;
     - "Family controls: daily limit, bedtime, bonus time" (step 7 needs an rc20 Kids build, so do it first);
     - "Calls and alarms during a break", the lock all pass on the Kids phone;
     - "Translations" step 5: parent and child phone in different languages;
     - "Kids with Accessibility off" (carried over from rc20; the new listing text says Accessibility is optional).
   - **Session 3, only if other makers' phones are at hand:** the battery steps and setting names in "Translations",
     and "App categories" on a second maker.
   - The "Update required" screen cannot be tried until two releases are on a track. `min_version_codes`
     is 10021, which forces nobody yet: builds older than rc21 have no such screen.
4. **Native readers (still open)** for es-419, pt-BR, hi-IN and id: consent, permission, strict mode and Kids linking
   screens first, then the "Blocking is off" card and Exam mode, these release notes and the new listing text.
   The rule was to announce a language only after its reader. This release breaks it: the notes and listing text in
   review already announce all four. If a reader finds a serious mistake before approval, use "Remove changes" in
   Publishing overview; after approval, fix it in the next release. Hold other announcements until the reader is done.
5. **Listing review (still open):** tick the checklist in `listing/README.md` for the new text of both apps.
6. **Store listing: sent.** The full descriptions in all five languages went with this release. The screenshots are
   still English.
7. **What's new: sent**, in all five languages for both apps. CI does not upload release notes; paste them by hand.
8. **When Play approves it**, move the text under "In review" into the live sections of the listing files.
