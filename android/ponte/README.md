# Valhalla Ponte
Liga o launcher ao firmware original da AYN, sem root. Só aceita pedidos de app assinado com a mesma chave.

| Pedido | Configuração do Android | Valores |
|---|---|---|
| `mode` | `performance_mode` | 0 Normal, 1 Performance, 2 High Performance |
| `fan` | `fan_mode` | 1 Silenciosa, 4 Inteligente, 5 Esporte |
| `hz` | `peak_refresh_rate` e `min_refresh_rate` | 60, 90, 120 |

Quem aplica no kernel é o serviço da própria AYN. `./build.sh saida.apk` monta sem Gradle.
