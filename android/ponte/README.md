# Valhalla Ponte
Liga o launcher ao firmware original da AYN, sem root. Só aceita pedidos de app assinado com a mesma chave.

| Pedido | Configuração do Android | Valores |
|---|---|---|
| `mode` | `performance_mode` | 0 Normal, 1 Performance, 2 High Performance |
| `fan` | `fan_mode` | 1 Silenciosa, 4 Inteligente, 5 Esporte |
| `hz` | `peak_refresh_rate` e `min_refresh_rate` | 60, 90, 120 |

`light` lê e grava a luz dos analógicos, esquerdo e direito: `on` em `joystick_light_enabled` (`1,1`) e `colors` em
`joystick_led_light_picker_color` (`#2BE0D8,#2BE0D8`). O brilho fica com o menu da AYN.

`screen` lê e grava `brightness` em `screen_brightness`, de 1 a 255. Com o brilho automático ligado, responde 0 e não grava.

`free` deixa em `valhalla_liberar` a lista de apps que o launcher quer encerrar. Quem encerra é o `stock/scripts/teto.sh`, com `am kill`, que só atinge os parados no fundo.

`boost` deixa em `valhalla_impulso` o plano de processador do jogo da frente: 0 normal, 1 impulso, 2 econômico, 3 mais econômico, 4 firme. Também é o `teto.sh` que aplica: só no Ultra e com um jogo na frente. No mesmo pedido, `valhalla_som_direto` diz se o jogo é pesado: então o equalizador (`android/som`) solta o som, que chega sem o atraso dele.

Quem aplica no kernel é o serviço da própria AYN. `./build.sh saida.apk` monta sem Gradle.
