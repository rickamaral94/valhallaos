# Do botão ao kernel: launcher e `valhallad`

Regra: **o launcher só diz que um ajuste foi aplicado depois que o kernel
confirma.** Na ROM ele nunca simula; se o serviço falhar, a pessoa vê o erro.

## Caminho de um ajuste

1. A pessoa escolhe um modo no launcher.
2. O launcher manda uma linha para `/dev/socket/valhallad`.
3. O `valhallad` confere quem pediu: UID dado pelo kernel, comparado com o do
   launcher em `/data/system/packages.list`. O SELinux já barra os outros apps.
4. A política decide (bateria, temperatura, Ultra) e o serviço escreve.
5. O serviço **lê de volta** e responde com o que está valendo.

| Ajuste | Onde acontece | Quem confere |
|---|---|---|
| CPU | `cpufreq/policy*/scaling_max_freq` | `valhallad`, relendo o nó |
| GPU | `kgsl-3d0/max_clock_mhz` | `valhallad`, relendo o nó |
| Ventoinha | cooling device `pwm-fan`, 9 níveis | `valhallad`; nunca abaixo da curva original |
| Taxa da tela | `peak_refresh_rate` / `min_refresh_rate` do Android | launcher, relendo a configuração |

Na taxa da tela, o que se confere é que o Android guardou o pedido. O sistema
ainda pode baixá-la por calor ou economia de bateria.

## Modo do console e modo do jogo

- **Console** (seção Energia): Econômico, Balanceado ou Performance. Vale na
  hora e continua depois de reiniciar.
- **Jogo** (X sobre o jogo): fica salvo e entra sempre que ele é aberto pelo
  launcher. Ao voltar para o launcher, retorna o modo do console.
- **Ultra** só existe por jogo, com confirmação. Bateria e temperatura são
  conferidas a cada abertura. Recusado, o jogo abre em Performance com aviso.
- Se o serviço não responder, o jogo abre mesmo assim e o launcher avisa.

## O serviço continua cuidando

- Confere tudo a cada segundo com um jogo aberto e a cada cinco fora dele.
  Enquanto o teto pedido não mudar, o serviço corrige apenas os valores acima
  dele. Se o Android reduzir o teto, o serviço respeita essa redução, inclusive
  quando muda apenas a ventoinha ou a taxa da tela. Os grupos de CPU são
  verificados separadamente. Uma troca de teto pelo perfil continua aplicando
  o novo pedido e conferindo a resposta do kernel.
- A ventoinha sobe na hora e só desce depois de 15 s.
- Sensor ilegível, falha de escrita ou parada do serviço levam ao Balanceado.
- Hardware diferente do esperado: não escreve nada e diz o que faltou.
- Toda mudança vai para `/data/misc/valhalla/audit.jsonl`, com cadeia de hash.

## Protocolo

Uma linha de pedido, uma linha JSON de resposta.

```
status
global mode=<eco|balanced|performance> hz=<n>
session id=<jogo> mode=<eco|balanced|performance|ultra> hz=<n> confirm=<0|1>
end
```

`verified` exige confirmação e leitura válida dos tetos de CPU e GPU dentro
dos limites. `limited` indica que pelo menos um teto lido está abaixo do pedido.
Isso, sozinho, não determina a causa da redução. `note` explica a decisão do serviço. Não existe
comando de shell, caminho, voltagem nem frequência livre.

## Limites conhecidos

- Voltar ao jogo pelos aplicativos recentes, sem apertar Jogar, usa o modo do
  console.
- "Ventoinha 100%" é o nível máximo da árvore de dispositivo da AYN, 175 de 255.
- Os limites de temperatura vieram do projeto e precisam ser medidos no aparelho.

## O que foi testado

Os testes do launcher apertam os botões do controle e conferem os valores nos
arquivos de CPU e GPU, passando pelo `valhallad` de verdade sobre uma cópia dos
nós do Portal (`ValhallaOsTest`). Nada foi executado no aparelho.

```bash
cmake -S supervisor -B build && cmake --build build -j && ctest --test-dir build
cd android/launcher
VALHALLAD=$PWD/../../build/valhallad gradle :app:testDebugUnitTest
```

Sem `VALHALLAD`, os testes que ligam as duas partes são pulados.

## Painel de desempenho do launcher 0.7.0

O pedido existente `status` também devolve `cpu_now_mhz`, `gpu_now_mhz`
e `sensor_ok`. O serviço consulta `scaling_cur_freq` do grupo principal e
`gpuclk` do KGSL, com alternativa em `devfreq/cur_freq`. O driver pode
informar a frequência solicitada. As leituras são amostras e não médias.
Zero significa ausência de amostra válida. Os campos antigos `cpu_mhz`
e `gpu_mhz` continuam sendo tetos. Se faltar leitura térmica válida, o
painel não exibe a temperatura anterior. Nenhuma regra de acesso nova
é necessária para compilar. A disponibilidade desses arquivos no Portal
e a leitura sob SELinux ainda dependem de teste no aparelho.
