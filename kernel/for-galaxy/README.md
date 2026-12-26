# "for Galaxy" no Odin 2 Portal

Levar ao Portal o que o Snapdragon 8 Gen 2 for Galaxy tem a mais. A CPU e a
GPU são casos diferentes. Fonte: `LineageOS/android_kernel_ayn_qcs8550-devicetrees`,
branch `lineage-24.0`, commit `a4c9c54`.

| Item | for Galaxy | Portal (QCS8550, msm-id 603) | Situação |
|---|---:|---:|---|
| GPU Adreno 740 | 719 MHz | 680 MHz | **patch pronto, não testado no aparelho** |
| CPU prime Cortex-X3 | 3.360 MHz | 3.187,2 MHz | **sem caminho conhecido pelo kernel** |

## GPU: `0001-gpu-719mhz-for-galaxy.patch`

- Copia o nível de 719 MHz que a Qualcomm usa no bin AC
  (`kalama-v2-gpu-pwrlevels.dtsi`): corner `SVS_L2`, bus 9/9/9 e o mesmo ACD.
  O nível de 680 MHz também passa a usar o bus da tabela AC (7/5/9).
- `SVS_L2` é um corner acima do usado em 680 MHz (`SVS_L1`). Isso substitui,
  **só para a GPU neste patch**, a regra "sem overvolt" de `opp_patch.py`:
  herdar `SVS_L1` deixaria 719 MHz abaixo da tensão especificada. O teto novo
  é o corner da Qualcomm para o clock; acima dele continua proibido.
- As regras térmicas e de bateria do kernel apontam para níveis da GPU **por
  índice**. Como entra um nível novo, os índices em `kalama-thermal-overlay.dtsi`
  sobem 1, para limitar nos mesmos MHz de antes. Não aplicar uma parte sem a outra.
- Os dois arquivos são compartilhados com outros aparelhos SM8550/QCS8550 da
  árvore. Usar somente num build do Portal.

Riscos:

- Na tabela da própria Qualcomm, 719 MHz só vale para chips com determinados
  códigos de seleção (`qcom,sku-codes`); os demais param em 680 MHz. O chip do
  Portal pode funcionar, travar ou mostrar artefatos: só medindo.
- Com o patch, 719 MHz vira o máximo do kernel. Na ROM, o `valhallad` baixa o
  teto assim que inicia e só libera 719 MHz no modo Ultra; antes de ele iniciar,
  ou usando este patch sem o serviço, nada restringe.
- Verificado: aplica na árvore e as tabelas compilam no `dtc`. Não verificado:
  build completo do kernel, boot e estabilidade.

O pacote sobre a LineageOS oficial leva a mesma mudança pronta
(`rom/package/`). Numa árvore de fontes, `rom/setup.sh` aplica este patch junto com o resto. À mão, só depois do gate de backup + firmware stock + restauração:

```bash
git -C kernel/ayn/qcs8550-devicetrees apply 0001-gpu-719mhz-for-galaxy.patch
```

## CPU: por que não há patch

O clock é do bloco `cpufreq_hw`/EPSS. O driver lê uma tabela já gravada pelo
firmware e só escolhe um índice dela. Na tabela lida de um QCS8550 real o
último item é 3.187,2 MHz. Um OPP de 3.360 MHz no DTS não cria esse índice;
portanto o OPP de CPU gerado por `opp_patch.py` não deve ter efeito.

Para confirmar no seu aparelho, sem root e sem alterar nada:

```bash
adb shell sh < tools/portal_check.sh
```

Se `cpu_max_khz` do prime mostrar 3360000, o chip já tem a tabela for Galaxy.
