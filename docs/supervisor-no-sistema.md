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
| Pisos no jogo | `min_clock_mhz`, `bus_dcvs`, `scaling_min_freq`, `sched_boost` | `valhallad`; solta ao sair do jogo |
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
- **Ultra** só existe por jogo. Jogo pesado já abre nele, com o plano de
  processador medido, se a pessoa não escolheu outro. A bateria é conferida a
  cada abertura. Recusado, o jogo abre em Performance com aviso.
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
meters
fan curve=<°C>:<%>,...   (ou curve=auto)
light                    (lê) ou light set=<0|1>:<brilho %>:<RRGGBB esquerdo>:<RRGGBB direito>
screen panel=<on|off>
global mode=<eco|balanced|performance> hz=<n>
session id=<jogo> mode=<eco|balanced|performance|ultra> hz=<n> confirm=<0|1>
end
```

`verified` exige confirmação e leitura válida dos tetos de CPU e GPU dentro
dos limites. `limited` indica que pelo menos um teto lido está abaixo do pedido.
Isso, sozinho, não determina a causa da redução. `note` explica a decisão do serviço. Não existe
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

## Uso de recursos na versão 0.7.1

O serviço guarda os caminhos dos controles após a descoberta. Em ciclo estável,
a ventoinha usa a leitura instantânea de CPU e GPU do próprio ciclo. A leitura
USB e a conferência dos limites continuam ativas. Se faltar uma
leitura válida em qualquer dos dois grupos usados pela ventoinha (CPU ou GPU),
o Ultra fica bloqueado. Uma falha na aplicação inicial também impede tentar
o Ultra de novo no meio do jogo.

Ao ficar oculto, o launcher descarta panoramas e reduz o limite estimado de
capas de 24 para 4 MiB. Antes, os dois caches juntos permitiam 30 MiB. Sob
aviso de pouca memória, limpa os dois. Imagens em uso podem continuar vivas.

### Coleta opcional no sistema original

Com Python 3 e ADB já autorizado no Windows, execute no PC, na raiz do projeto.

```
py tools/portal_resources.py sessao-a.csv --amostras 300
```

São cerca de dez minutos, com pausa de dois segundos entre amostras. O CSV
é criado apenas no PC. O script não escreve no aparelho, não pede root e não
coleta identificadores ou nomes de apps. Campos inacessíveis ficam em branco.
O uso da CPU começa na segunda amostra e exclui espera por entrada e saída.
As frequências são instantâneas por grupo de CPU e para a GPU. Frequência
não indica ocupação da GPU. A coluna espera_ram_10s_pct mostra a média
de tempo com alguma tarefa esperando memória nos últimos dez segundos (PSI).
Swap ocupada, isoladamente, não demonstra falta de RAM.

Para comparar versões, repita o mesmo trecho do jogo, perfil, resolução,
brilho, taxa da tela e temperatura inicial. Use a mesma coleta nos dois
casos e registre separadamente os tempos de quadro do emulador. Compare
os piores trechos com a pressão de memória e o uso por núcleo antes de
ajustar memória comprimida, encerramento de apps ou limites de processamento.
