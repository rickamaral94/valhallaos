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
  Se algo levantar um limite, ele corrige.
- A ventoinha sobe na hora e só desce depois de 15 s.
- Sensor ilegível, falha de escrita ou parada do serviço levam ao Balanceado.
- Hardware diferente do esperado: não escreve nada e diz o que faltou.
- Toda mudança vai para `/data/misc/valhalla/audit.jsonl`, com cadeia de hash.

## Protocolo

Uma linha de pedido, uma linha JSON de resposta.

```
status
meters
fan curve=<°C>:<%>,...   (ou curve=auto)
screen panel=<on|off>
global mode=<eco|balanced|performance> hz=<n>
session id=<jogo> mode=<eco|balanced|performance|ultra> hz=<n> confirm=<0|1>
end
```

`verified` diz se o kernel confirmou; `limited`, se ele está segurando os
clocks por calor; `note`, por que o modo atual não é o pedido. Não existe
comando de shell, caminho, voltagem nem frequência livre.

## Ferramentas durante o jogo

| Função | Onde se liga | Como funciona |
|---|---|---|
| Painel de FPS | X sobre o jogo | `meters`: quadros que chegaram à tela (`measured_fps`), GPU, CPU, ventoinha; bateria pelo Android |
| Curva da ventoinha | Energia | Só acrescenta: curva original, 100% em emergência e sensor ilegível mandam mais |
| Turbo e toque mapeado | X sobre o jogo | Serviço à parte, `valhalla-input` |
| TV | Ajustes | Espelhar ou abrir direto na TV; `screen panel=off` apaga a tela do Odin só com TV no cabo |

O FPS é o que a tela mostrou. Com espelhamento, sobreposições animadas ou
geração de quadros, ele pode diferir do que o jogo calculou.

O `valhalla-input` segura o controle embutido e entrega ao jogo uma cópia mais
uma tela de toque virtual. O socket é `/dev/socket/valhalla-input`, com a mesma
conferência de UID:

```
play rot=<0-3> hz=<5-30> turbo=a,rb touch=x@5000:7000 move=1500:7500:900 look=8000:4000:2000
stop
status
```

Posições vão de 0 a 10000. SELECT e START segurados por 2 s devolvem o controle;
se o processo cair, o kernel devolve sozinho. Sem plano ativo ele não faz nada.

Turbo e toque automático podem ser proibidos em jogos online. A escolha é da
pessoa, por jogo.

## Limites conhecidos

- **Ferramentas do jogo:** nada disso rodou no Odin. Falta conferir lá a
  orientação dos toques, o atraso do controle virtual, a tela apagada com TV,
  o botão de ligar enquanto um plano está ativo e o FPS com a TV conectada.
- Toque mapeado só funciona com o jogo na tela do Odin (ou espelhado).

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
