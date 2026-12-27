# Ultra no firmware original: situação em 26/12/2026

## Confirmado (só leitura)
- Chip tipo AC. A tabela da Qualcomm dentro do firmware prevê 719 MHz para AC.
- Bootloader consta desbloqueado. Falta confirmar no modo de gravação.
- Partição ativa: b. Tabela em uso: a do QCS8550.
- O serviço da AYN (pservice) controla a GPU por número de nível e, pelo que
  está escrito nele, roda /data/boot_start.sh ao ligar. Não testado.

## Montado no PC, em C:\valhalla\stock-ultra
- vendor_boot_b-ultra.img: 14 bytes diferentes da original; mesmo tamanho.
- 680 e 615 MHz viram 719 e 680 MHz. O nível de 615 MHz deixa de existir.
- dtbo não muda. Limites de calor e bateria continuam nos mesmos níveis.
- vendor_boot_b-original.img: cópia para voltar, igual ao backup conferido.

## Consequências
- Sem script, 719 MHz fica liberado em todos os modos da AYN.
- Nos modos em que a AYN fixa o mínimo em 615 MHz, o mínimo passa a 680 MHz:
  tende a gastar e esquentar mais.

## Ainda não testado
- Nada foi gravado nem executado no Odin. Ganho não medido.
- Scripts em valhallaos/stock/scripts: só a sintaxe foi conferida.
- Restauração pelo modo de gravação nunca foi ensaiada.

## Memória (leitura única, em repouso)
- 11,3 GB no total, cerca de 7 GB disponíveis; troca quase sem uso.
- MGLRU (gestão de memória mais nova) existe no kernel e está desligada.

## ChatGPT
- Conversa lida inteira. Imagens e arquivos não abriram no link compartilhado.
