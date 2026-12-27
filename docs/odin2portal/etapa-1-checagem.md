# Etapa 1: checagem só de leitura (26/12/2026)

Nada foi instalado, gravado ou alterado no Odin. Número de série omitido.

## Aparelho
| Item | Valor lido |
|---|---|
| Modelo | AYN Odin2 Portal (kalama, QCS8550, revisão 2.0) |
| Android | 13 (SDK 33), correção de segurança 2024-01-01 |
| Firmware | Odin2Portal_V1.0.0.338_20260319_184645_user |
| Kernel | 5.15.123-android13-8 |
| Slot ativo | _b |
| RAM / swap | 11.535.452 kB / 4.194.300 kB |
| Armazenamento | 457 GB, 370 GB usados, 87 GB livres |
| Tela | 1080x1920, modos de 60 e 120 Hz listados |

## Clocks máximos
| Bloco | Máximo |
|---|---|
| CPU 0-2 | 2016,0 MHz |
| CPU 3-6 | 2803,2 MHz |
| CPU 7 (prime) | 3187,2 MHz (tabela comum) |
| GPU Adreno 740v2 | 680 MHz |

GPU, níveis: 680, 615, 550, 475, 401, 348, 295, 220, 124,8 MHz. Não há 719 MHz no sistema original.

## Bootloader: consta como DESBLOQUEADO
- ro.boot.flash.locked = 0
- ro.boot.vbmeta.device_state = unlocked
- ro.boot.verifiedbootstate = orange
- sys.oem_unlock_allowed = 0 (a chave "Desbloqueio de OEM" está desligada)

É o que o Android informa; não foi conferido no modo de gravação.
Origem: segundo o dono, o aparelho já veio assim, com o firmware original da AYN (informado por voz, não verificado).
Nenhum su no PATH do shell e nenhum app Magisk/KernelSU/APatch/SuperSU encontrado.

## Estado no momento da leitura (não é medição de desempenho)
- performance_mode=2, fan_mode=4, fan_speed=100; tela fixada em 120 Hz.
- Na tela inicial, 5 leituras em cerca de 5 s: CPU sempre nos máximos e GPU em 615 MHz.
- Bateria 53%, 33,0 °C, carregando. CPU 38 a 42 °C, GPU 38 a 39 °C.
- Para a etapa 3, esses ajustes precisam ser anotados e mantidos iguais.

## PC
- valhalla-launcher-0.5.0.apk e valhalla-odin2portal-teste4.zip: sha256 corretos.
- platform-tools 37.0.3 baixado do Google; assinatura válida.
- Repositório clonado; branch claude/adoring-dirac-saqk0o em d7ebf74.
- Ausentes: Valhalla-OS-0.7.1-dev.zip e Valhalla-OS-Recursos-Jogos-dev.zip.

## Não verificado
- Se este é o firmware mais recente da AYN.
- "Run script as Root" nas configurações do Odin (etapa 4).
- Ventoinha: nenhum controle de ventoinha apareceu na lista de cooling devices lida.
- Estado do bootloader pelo próprio modo de gravação (exige reiniciar).
