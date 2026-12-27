# Ultra 719 MHz com Zelda BOTW, 26/12/2026
Limite do jogo em 60 FPS, personagem parado, modo Normal, ventoinha 4, sem cabo. Ordem 680, 719, 719, 680, 680, 719 MHz, 90 s cada.

**Resultado: 719 MHz falhou. O teste não mede ganho.**
- Trecho 1, 680 MHz: 48,4 FPS (47,8 a 49,4), 8,8 W, GPU 99% ocupada, GPU 66 °C, CPU 77/81 °C.
- Ao liberar 719 com o jogo rodando, o FPS caiu para ~1 em segundos. O consumo caiu para ~2,3 W, com a GPU ainda marcando 99% e 719 MHz.
- Os trechos 3 a 6 ficaram em ~1 FPS, inclusive os dois de 680. Não servem para comparar.
- O jogo não fechou, a imagem ficou correta e o contador de falhas da GPU ficou em 0. Os envios à GPU passaram a levar ~60 a 115 ms.
- Com o jogo em 1,7 FPS e 680 no sysfs, sair para o launcher fez a GPU reiniciar (reset_count 151 para 153). Ao voltar: 48 a 49 FPS por 12 s.

**Leitura**
- O relógio informado não era o real: a GPU rodava dezenas de vezes mais devagar (hipótese: a mudança para 719 não se completou e ela ficou num relógio mínimo até ser reiniciada).
- Não foi por calor: GPU em 61 a 67 °C na virada, sem corte.
- Uma ocorrência só. Falta saber se falha sempre em 719 ou só na troca com a GPU em carga.
- O script não percebeu a falha e terminou como "completo"; precisa parar quando o FPS desaba.
- Com a trava em 680, o jogo roda como antes. Depois de reiniciar, o máximo volta a 719 e a falha pode acontecer em qualquer jogo pesado.

# Investigação (só leitura), 26/12/2026, até 23:55
- A tabela gravada (719/224, 680/192, ACD e barramento) é idêntica à da Qualcomm para o nível de 719 MHz (dtb 536, bin com o código 3). Não foi erro de edição.
- Registro do kernel (guardado em C:\valhalla\build\dmesg-ultra.txt): nenhum erro de relógio, tensão ou GMU no instante da troca (~23:37:39).
- Os avisos "CP: AHB bus error" aparecem o tempo todo com o jogo aberto, inclusive a 48 FPS; não explicam a queda.
- clk_measure de gpu_cc_gx_gfx3d_clk devolve 0 mesmo com a GPU a 99%: não serve para medir o relógio real aqui.
- Queda de velocidade: 48,4 para ~1,7 FPS, ~28 vezes. Compatível com um relógio de poucas dezenas de MHz, não medido.
- Hipóteses em aberto: (A) a troca de relógio feita pelo firmware da GPU não se completa em 719; (B) uma proteção elétrica da GPU (corrente ou tensão) freia o chip e só solta quando a GPU desliga.

# Teste curto: acordar direto em 719 (26/12/2026, 23:55)
- 680 antes: 47,4 a 48,6 FPS. GPU dormindo, máximo e mínimo postos em 719: aceito, 719 no sysfs.
- Ao abrir o jogo já em 719: 0 / 1,7 / 1,5 FPS, com a GPU a ~50 °C. O script parou em 3 leituras.
- De volta a 680, depois de passar pelo launcher: 47,9 a 48,5 FPS. O jogo não fechou.
- O contador de freio da proteção de corrente (bcl_throttle_time_us) ficou em 521 do começo ao fim, inclusive durante a falha.
- Nenhum erro novo do kernel sobre a GPU.
- Conclusão: a falha se repetiu nas duas tentativas e não depende da troca em carga nem do calor. 719 MHz não funciona neste Odin com esta configuração. A causa interna (firmware da GPU ou limite do chip) não foi identificada.

# Por que falha, se o "for Galaxy" roda a 719? (27/12/2026, só leitura)
Lido no aparelho e nas tabelas da Qualcomm que vêm na imagem original:
- O chip se identifica como QCS8550 (soc_id 603, KalamaP QCS), feature_code AC, pcode 3. AC é a mesma etiqueta do Galaxy (SM8550-AC, soc_id 536).
- Mas a CPU para em 3,19 GHz; a do Galaxy vai a 3,36. A peça não foi liberada com as velocidades do Galaxy.
- Teto da GPU nas tabelas: 603 (Odin) 680 MHz em qualquer etiqueta; 536 com etiqueta AC 719 MHz no nível 224; 601 (KalamaP SG) 1000 MHz no nível 432.
- Nosso teste usou exatamente a linha do Galaxy: 719 MHz, nível 224, mesmo ACD. Falhou nas duas vezes, inclusive a ~50 °C.

Conclusão provada: mesmo projeto de chip, liberado de fábrica com outro limite; copiar a linha do Galaxy não basta.
Hipóteses, não provadas: (A) esta peça precisa de mais tensão que o nível 224 em 719 MHz; (B) firmware da GPU ou energia da placa freia acima de 680.
Teste que separaria as duas: 719 no nível 256. Exige regravar vendor_boot_b. Ganho máximo teórico 5,7% (49 para ~52 FPS no BOTW). Não feito.

# Escada: 719 na tensão 256 e 692 na 224 (27/12/2026, 10:22, autorizado pelo usuário)
BOTW parado no mesmo lugar, 14 leituras por trecho: 680 = 49,3 / 48,9 / 48,8 FPS; 692 = 49,4 FPS (cerca de +0,3, menos de 1%); 719 = 1,3 / 0 / 1,6 FPS, com a GPU a 46 °C.
- 719 desaba também com um nível de tensão a mais. Não é calor, nem o contador de freio (503 do começo ao fim).
- 692 funciona. O limite prático está entre 692 e 719, coerente com o relato do XDA (visto só em trecho de busca). Causa interna não identificada.
- Saves iguais antes e depois. Original regravado e conferido. Recomendação: encerrar o overclock.
- Defeito do roteiro: a linha "fim" mostra o FPS no lugar do MHz (variável repetida), corrigido depois.

# Por que ~1 FPS? Leitura do gerador e do firmware da GPU (27/12/2026, só leitura)
- 49 FPS em 680 MHz viram ~1,4 FPS se a GPU cair para 19,2 MHz, o relógio básico: bate com 0 a 1,7 medido.
- O gerador (gpu_cc_pll0) pode ser lido ao vivo em /sys/kernel/debug/clk. Em 401 MHz mostrou L=0x29 e alpha=0xc555, o previsto.
- gmu_gen70200.bin (firmware da GPU) programa L = MHz*2/19,2: 680=70, 692=72, 700=72, 706=73, 719=74. Pede a troca, espera a confirmação e, sem ela, sai com erro. 19,2 MHz é uma das fontes possíveis.
- O 700000 encontrado no firmware é o mínimo do gerador, não um limite.
- Relatos no XDA (só trechos de busca, não verificados): 8 Gen 2 fora do Galaxy limitado a 692 MHz; Galaxy vai a 730 e falha em 731.
- Hipótese: trava de fábrica no multiplicador. Não provada.
- Preparadas, NÃO gravadas: vendor_boot_b-fronteira.img (719/706/700/680) com teste-fronteira.sh, que lê o gerador em cada passo; vendor_boot_b-692.img (692 só no Ultra, sai 615).
- Launcher 0.13.2 e teto.sh já separam Ultra (nível mais alto) de Performance (680).

# Fronteira: 700, 706 e 719 com o gerador lido ao vivo (27/12/2026, 10:40, autorizado)
- 680: 48,6 FPS (12 leituras) e de novo ~49 no fim. 700: 1,0 FPS; 706: 1,0; 719: 1,1 (3 leituras cada, GPU a 41-43 °C).
- O gerador (PLL) estava TRAVADO e certo em todos: MODE=0xe0000005, L=0x46 (680), 0x48 (700), 0x49 (706), 0x4a (719).
- Derruba a hipótese do multiplicador: 692 e 700 usam o mesmo 72 e só 692 funciona. O problema vem depois do gerador, com corte entre 692 e 700 MHz.
- Leitura: algo no próprio chip mede ou limita a frequência e segura a GPU. Compatível com limite de fábrica (o Galaxy aceitaria mais). O mecanismo não foi visto.
- Depois do teste, uma leitura do bloco de registradores da GPU (build/os/NAO-USAR-reg.sh.txt) derrubou o Odin, que reiniciou sozinho. Causa provável: ler com a GPU desligada. Não repetir.
- Original regravado e conferido.

# 692 MHz gravado como Ultra e teste longo (27/12/2026, 10:49 a 10:57, autorizado)
- vendor_boot_b = imagem 692 (822d51e1...). BOTW parado, teto ligado, ventoinha Esporte.
- Ultra: 40 leituras em ~6 min, sempre 692 MHz, media 49,9 FPS (49,3 a 50,3), nenhum reset da GPU nem falha no log.
- Performance no fim, mesma cena: 680 MHz, 49,3 a 49,9 FPS. Balanceado: 550 MHz, 39,6 a 39,8. Ultra de novo: 692, 49,8 a 50,1. Ganho ~1%.
- Picos no Ultra longo: CPU 93,9 C (limite combinado 95), GPU 71,4, placa 55,8, bateria 30.
- Um jogo so, parado, carregador ligado. Falta testar outros jogos e sessao longa de verdade.
