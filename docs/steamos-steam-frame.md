# SteamOS / Steam Frame → Valhalla OS (Odin 2 Portal Pro, Snapdragon 8 Gen 2)

Avaliação em 26/12/2026. Sem copiar código proprietário; apenas componentes abertos e conceitos.

## O que a Valve fez no Steam Frame

- Hardware: Snapdragon 8 Gen 3 (SM8650, Adreno 750), 16 GB LPDDR5X, SteamOS 3 (Arch/Holo, ARM64), tela 72–144 Hz.
- Três caminhos de execução: nativo ARM64; Windows x86/x86-64 via Proton + FEX; Android via Lepton (container derivado de Waydroid/LineageOS/AOSP, ferramenta MIT, rootfs GPL-3.0).
- Gráficos: Mesa Turnip (aberto) em vez do driver Vulkan proprietário da Qualcomm, com trabalho pesado em LRZ, autotuner/binning, preempção entre tiles, IR3, Perfetto e CI com replay de traces em hardware Adreno real.
- Kernel: árvore Valve próxima do mainline (fontes publicadas em tarballs; relatos de linux-72-deckard/SM8650), não kernel vendor Android.
- Compositor: gamescope (aberto) — micro-compositor Wayland/DRM-KMS, direct scanout, frame limit, resolução virtual, FSR/NIS/SGSR, HDR/VRR.
- Frontend: cliente Steam proprietário (Game Mode) + KDE Plasma desktop. Base do SteamOS aberta; cliente Steam e marcas Valve, fechados.
- Energia: perfis por jogo herdados do Deck (frame limit + refresh casados, teto de potência, overlay), atualizações de eficiência no Frame (SteamOS 0.4: até 12% segundo a Valve).

## Aproveitável na Valhalla OS Android (8 Gen 2 / Adreno 740)

1. **Conceito de três caminhos**, invertido: Android nativo é o caminho principal; PC Windows entra como camada opcional (Wine/Proton ARM64EC + FEX ou Box64 + DXVK/VKD3D-Proton + Turnip), como Winlator/GameNative já provam no 8 Gen 2. FEX é MIT, Proton/DXVK/VKD3D são abertos (licenças próprias), mas exigem rootfs/container e integração — não é só instalar APK.
2. **Turnip como driver de primeira classe**: já é nosso caminho. Lições do Frame: LRZ correto, autotuner GMEM/SYSMEM medido, preempção/latência, Perfetto, per-game workarounds em vez de desligar otimização, CI com traces. No Android o backend é KGSL (kernel vendor), não MSM/DRM mainline; parte do ganho do Frame não transfere automaticamente.
3. **Perfis por jogo estilo Deck**: frame cap casado com refresh (40/45/60/120), teto de potência/clock, overlay de frametime, perfil salvo por título. É o desenho já adotado nos perfis Valhalla OS.
4. **Frontend Game Mode**: biblioteca, continuar jogando, quick access de performance, overlay — conceito, não código do cliente Steam.
5. **Shader/code cache persistente** (FEX/Proton e Turnip): pré-compilação/cache por jogo para cortar stutter, com limite e limpeza.
6. **Verificação por jogo** estilo Frame Verified: selo próprio Valhalla OS com preset testado (perfil, Turnip, refresh, resolução).
7. **Atualização atômica/OTA assinado** e canais estável/beta, como conceito de produto.

## Não aproveitável / não transferir

- Cliente Steam, SteamVR, tracking/passthrough/foveated streaming: proprietários e/ou VR.
- Kernel mainline SM8650 e device trees do Frame: Odin 2 Portal é SM8550 com kernel vendor Android/LineageOS; mainline no Portal é outro projeto (bootloader/ABL), fora do escopo Android.
- Lepton: resolve Android dentro de Linux; na Valhalla OS Android já é o sistema. Só interessa se um dia houver modo Linux dual-boot.
- gamescope como código: é Wayland/DRM; Android usa SurfaceFlinger. Aproveita-se o conceito (frame pacing, resolução virtual, upscaling SGSR/FSR, direct scanout) via APIs Android/HWC, não o binário.
- Números do Frame (bateria, fps, eficiência) não extrapolam para o Portal: SoC, tela, térmica e fan são outros.

## Próximos experimentos (sem flash, medindo)

1. Baseline PC no Android: um jogo Windows leve via stack aberta (FEX/Box64 + Wine/Proton + DXVK + Turnip nosso) vs. mesmo título nativo/emulador, câmera fixa, frametime p95/p99, temperatura e W.
2. Cache: medir stutter de shader com/sem cache persistente Turnip e code cache FEX.
3. Perfis: validar cap 40@120 / 45@90-equivalente no painel 120 Hz do Portal (40/60/120) em frametime e bateria.
4. LRZ/autotuner: A/B Turnip com tracepoints/Perfetto nos ports BOTW/TOTK, sem prometer ganho.
5. Frontend: quick access overlay de performance por jogo no mock, depois launcher Android.

Gate inegociável continua: backup + firmware stock AYN antes de qualquer flash.
