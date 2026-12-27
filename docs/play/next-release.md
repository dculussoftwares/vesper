# Next Play release (after v0.1.0-rc20)

Covers `v0.1.0-rc20..b182eebc`. Live build: `v0.1.0-rc20` (versionCode 10020).

**State on 2026-12-27:** the tag `v0.1.0-rc21` (versionCode 10021) already points at `b182eebc` and was pushed that
day. Its release workflow was still running when this was written. Check that it finished, and do the Publishing
overview check below. If any of the three features in "Only if merged first" is merged, release a later tag instead.

## Release notes ("What's new")

Each block is at most 500 characters. **The translations are machine written and need a native reader.**

### Vesper

<!-- notes:vesper:en-US -->
```text
• Now also in Spanish, Portuguese, Hindi and Indonesian
• New: Pause before opening
• Block Social, Games or Video together
• Strict mode makes a block harder to undo
• Calls and alarms are never blocked
• Home screen widget and Quick Settings tile
• Weekly report and your own daily goal
• Child phones: daily limit, bedtime and extra time (update Vesper Kids too)
• Stats now include crash reports, so we ask again if you said yes
```

<!-- notes:vesper:es-419 -->
```text
• Ahora también en español, portugués, hindi e indonesio
• Nuevo: Pausa antes de abrir
• Bloquea juntos Redes sociales, Juegos o Video
• Modo estricto: cuesta más deshacer un bloqueo
• Las llamadas y alarmas nunca se bloquean
• Widget y mosaico de Ajustes rápidos
• Informe semanal y tu propia meta diaria
• Teléfonos de hijos: límite diario, hora de dormir y tiempo extra (actualiza Vesper Kids)
• Las estadísticas incluyen informes de fallas: si aceptaste, preguntamos de nuevo
```

<!-- notes:vesper:pt-BR -->
```text
• Agora também em português, espanhol, hindi e indonésio
• Novo: Pausa antes de abrir
• Bloqueie juntos Redes sociais, Jogos ou Vídeo
• Modo rigoroso: fica mais difícil desfazer um bloqueio
• Ligações e alarmes nunca são bloqueados
• Widget e botão nas Configurações rápidas
• Relatório semanal e sua própria meta diária
• Celulares dos filhos: limite diário, hora de dormir e tempo extra (atualize o Vesper Kids)
• As estatísticas incluem relatórios de falhas: se você aceitou, perguntamos de novo
```

<!-- notes:vesper:hi-IN -->
```text
• अब हिन्दी, स्पैनिश, पुर्तगाली और इंडोनेशियाई में भी
• नया: खोलने से पहले पॉज़
• सोशल, गेम या वीडियो को एक साथ ब्लॉक करें
• सख्त मोड: ब्लॉक हटाना मुश्किल बनाएँ
• कॉल और अलार्म कभी ब्लॉक नहीं होते
• होम स्क्रीन विजेट और क्विक सेटिंग टाइल
• हफ़्ते की रिपोर्ट और आपका अपना रोज़ का लक्ष्य
• बच्चे का फ़ोन: रोज़ की लिमिट, सोने का समय और अतिरिक्त समय (Vesper Kids भी अपडेट करें)
• आँकड़ों में अब क्रैश रिपोर्ट भी: आपने हाँ कहा था तो हम फिर पूछेंगे
```

<!-- notes:vesper:id -->
```text
• Kini juga dalam bahasa Indonesia, Spanyol, Portugis, dan Hindi
• Baru: Jeda sebelum membuka
• Blokir Sosial, Game, atau Video sekaligus
• Mode ketat: blokir lebih sulit dibatalkan
• Telepon dan alarm tidak pernah diblokir
• Widget layar utama dan ubin Setelan Cepat
• Laporan mingguan dan target harianmu sendiri
• Ponsel anak: batas harian, waktu tidur, dan waktu tambahan (perbarui juga Vesper Kids)
• Statistik kini memuat laporan error: kalau dulu setuju, kami tanya lagi
```

### Vesper Kids

<!-- notes:kids:en-US -->
```text
• Now also in Spanish, Portuguese, Hindi and Indonesian
• Parents can set a daily screen time limit and a bedtime, and give extra time
• Your home screen shows the limit, the time left and bedtime
• Calls and alarms are never blocked
Parents: update Vesper on your phone too.
```

<!-- notes:kids:es-419 -->
```text
• Ahora también en español, portugués, hindi e indonesio
• Los padres pueden fijar un límite diario y una hora de dormir, y dar tiempo extra
• La pantalla de inicio muestra el límite, el tiempo restante y la hora de dormir
• Las llamadas y alarmas nunca se bloquean
Padres: actualicen también Vesper en su teléfono.
```

<!-- notes:kids:pt-BR -->
```text
• Agora também em português, espanhol, hindi e indonésio
• Os pais podem definir um limite diário e um horário de dormir, e dar tempo extra
• A tela inicial mostra o limite, o tempo restante e a hora de dormir
• Ligações e alarmes nunca são bloqueados
Pais: atualizem também o Vesper no celular de vocês.
```

<!-- notes:kids:hi-IN -->
```text
• अब हिन्दी, स्पैनिश, पुर्तगाली और इंडोनेशियाई में भी
• माता-पिता रोज़ की लिमिट और सोने का समय तय कर सकते हैं, और अतिरिक्त समय दे सकते हैं
• होम स्क्रीन पर लिमिट, बचा हुआ समय और सोने का समय दिखता है
• कॉल और अलार्म कभी ब्लॉक नहीं होते
माता-पिता: अपने फ़ोन पर Vesper भी अपडेट करें।
```

<!-- notes:kids:id -->
```text
• Kini juga dalam bahasa Indonesia, Spanyol, Portugis, dan Hindi
• Orang tua bisa mengatur batas harian dan waktu tidur, serta memberi waktu tambahan
• Layar beranda menampilkan batas, sisa waktu, dan waktu tidur
• Telepon dan alarm tidak pernah diblokir
Orang tua: perbarui juga Vesper di ponselmu.
```

## Only if merged first (not in the notes above)

None of these was on `main` at `b182eebc`. The lines are written from the feature names only: check each against the
merged code. The notes are nearly full, so first delete the widget line and the weekly report line (the sixth and
seventh); then any one line below fits under 500 characters in every language, and so do the first two together.
Count again before adding all three. The setup warning may also belong in Vesper Kids (check what was built).

| Language | Setup warning | Exam mode | Play rating prompt (suggest leaving it out) |
|---|---|---|---|
| en-US | `• A warning when setup means blocking can't work` | `• New: Exam mode` | `• You can now rate Vesper from inside the app` |
| es-419 | `• Aviso si la configuración impide bloquear` | `• Nuevo: Modo examen` | `• Ya puedes calificar Vesper desde la app` |
| pt-BR | `• Aviso quando a configuração impede o bloqueio` | `• Novo: Modo prova` | `• Agora dá para avaliar o Vesper pelo app` |
| hi-IN | `• सेटअप की कमी से ब्लॉकिंग न हो पाए तो चेतावनी` | `• नया: परीक्षा मोड` | `• अब ऐप से ही Vesper को रेटिंग दें` |
| id | `• Peringatan jika pengaturan membuat blokir tidak jalan` | `• Baru: Mode ujian` | `• Kini bisa menilai Vesper dari dalam aplikasi` |

Also for these, if merged: add them to the proposed listing text (`listing/vesper.md`), use the app's own translated
feature names, add their manual checks to the phone sessions, and for the rating prompt add the Play review library to
the lists in `community-posts.md`.

## Only the owner can do

1. **Publishing overview first.** Pushing any `v*` tag uploads from CI and also **sends saved, unsent Play Console
   changes for review**. Open Publishing overview before every tag, and now to see what the `v0.1.0-rc21` push sent.
2. **Data safety form, Vesper** (Play Console > App content > Data safety), before any build after rc20 rolls out.
   Under **App info and performance** add:

   | Question | Crash logs | Diagnostics |
   |---|---|---|
   | Collected | Yes | Yes |
   | Shared | No | No |
   | Processed ephemerally | No | No |
   | Required, or can users choose | Users can choose | Users can choose |
   | Why collected | Analytics | Analytics |

   No other answer changes because of rc20..b182eebc in `DATA_SAFETY.md`. **Vesper Kids: no change.**
3. **Phone checks** on the release build from the internal track (details in `docs/qa/pending-manual-checks.md`).
   - **Session 1, one phone** (vivo, Samsung or Xiaomi), updated over rc20 with a few blocks already saved:
     - old blocks are still there, and someone who had said yes to stats is asked again;
     - "Standard engine", with Accessibility off and then on;
     - "Pause before opening" and "App categories", including strict mode's question when a category is removed;
     - "Calls and alarms during a break" (needs a second phone only to place the call);
     - "Translations": language picker, fit at large font, the strict mode sentence can be typed;
     - no pending entry exists for these, so just try them: each strict level and the emergency unlock, the widget,
       the Quick Settings tile, the daily goal and the week view in Insights.
   - **Session 2, two phones** (parent plus Kids, both on the new build):
     - "Family controls: daily limit, bedtime, bonus time" (step 7 needs an rc20 Kids build, so do it first);
     - "Calls and alarms during a break", the lock all pass on the Kids phone;
     - "Translations" step 5: parent and child phone in different languages;
     - "Kids with Accessibility off" (carried over from rc20; the new listing text says Accessibility is optional).
   - **Session 3, only if other makers' phones are at hand:** the battery steps and setting names in "Translations",
     and "App categories" on a second maker.
   - The "Update required" screen cannot be tried until two releases are on a track. Leave `min_version_codes` at 0.
4. **Native readers** for es-419, pt-BR, hi-IN and id: consent, permission, strict mode and Kids linking screens
   first, then these release notes and the proposed listing text. Announce a language only after its reader.
5. **Store listing:** paste the "Proposed for the next release" sections of both listing files at rollout (the live
   text says the apps are English only, which stops being true), and tick the checklist in `listing/README.md`. The
   screenshots are still English.
6. **Roll out**, then move the proposed text into the live sections of the listing files.
