# Valhalla OS — UX de console (26/12/2026)

Pedido do Ricardo: fazer todos os itens para o console mais compatível,
leve e usual. Protótipo seguro, **sem flash**; backup + firmware stock da
AYN seguem como gate só de instalação. Lógica pura em `tools/ux_plan.py`,
política em `config/ux.json`, mock em `frontend/index.html` (seção
**Console** + busca na biblioteca), espelho Kotlin em
`android/launcher/.../model/UxModels.kt`.

1. **Compatibilidade com selo e fallback** — selo `verified` só com
   evidência medida (aparelho/data/método); sem evidência rebaixa para
   candidato; crashes repetidos viram `broken`. Fallback em um toque, nesta
   ordem: preset → rollback Turnip → resolução 80% → perfil Balanceado →
   reconstruir cache de shader → driver do sistema. Nunca apaga save,
   nunca overvolt, nunca promete ganho sem A/B. BOTW verificado, TOTK
   candidato (baseline pendente).
2. **Biblioteca única** — Android, ports, emuladores e camada PC numa
   grade, busca sem acento, favoritos e “continuar jogando” primeiro,
   coleções e capas locais/do usuário (sem asset protegido sem licença).
3. **Suspensão instantânea** — freeze, retoma de onde parou (meta ≤2 s),
   1 suspenso na v1, backup de save ao suspender e **nunca matar sem
   avisar**; sob pressão de memória, backup e pergunta. Online/anti-cheat
   que proíbe freeze fica fora. Freeze garantido só na ROM.
4. **Saves protegidos** — backup automático (suspender, antes de update de
   jogo/OTA, diário se jogou), 10 versões com sha256, versão pré-update
   fixada e **teste de restauração obrigatório**.
5. **Sistema leve** — boot direto no frontend (alvo 20 s), background
   congelado/adiado durante o jogo (indexação, miniaturas, updates, sync),
   orçamento de CPU de fundo ≤5% e overlay ≤0,2 ms. Nunca congela jogo em
   primeiro plano, entrada, áudio, sistema crítico ou rede de jogo online.
6. **OTA com rollback** — canais stable/beta, assinado, slots A/B, exige
   backup verificado e bateria ≥50% ou carregador; falha de boot volta
   sozinho, 3 crashes em 24h oferecem rollback, 24h limpas promovem o
   slot. Nunca relock sem AVB confirmado, nunca apaga saves, root não é
   preservado por padrão.
7. **Controles prontos** — layout Xbox/Switch/posicional por jogo, macros
   (≤16 passos, ≤3 s, desligadas em online/anti-cheat), calibração guiada
   de deadzone (0–30%) e gatilhos. Home/voltar nunca ficam sem saída.
8. **Ajuda simples** — diagnóstico em pt-BR claro, uma ação por vez:
   calor, bateria, espaço, travadinhas, abaixo do alvo, jogo que fechou,
   backup velho, atualização pronta. Sem culpar o usuário, sem jargão,
   sem sugerir overvolt ou apagar save.

## Testes

`tests/test_ux.py` cobre selos, biblioteca/busca, máquina de suspensão,
rotação de saves, sistema leve, gates de OTA, controles/macros,
diagnóstico e matriz stress (>1.000 cenários). Limite honesto: launcher
não compilou aqui (sem JDK/SDK) e nada de hardware foi exercitado.
