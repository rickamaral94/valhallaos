# Valhalla OS — bateria de testes 26/12/2026

## Ambiente escolhido e por quê
- Sem Android SDK, Java, adb ou `/dev/kvm` nesta VM: emulador Android rodaria sem aceleração (lento e sem relação com o Odin 2 Portal Pro). Instalar SDK + system image seriam vários GB para provar pouco.
- Melhor forma aqui: testes unitários da lógica pura + simulações dry-run de todas as políticas + frontend real em Chromium headless (Playwright, venv em /tmp) a 1920×1080, resolução do painel do Portal.
- Nada foi instalado no aparelho; nenhum flash/root.

## Resultados
- **23/23 testes unitários verdes** (apps/Google, presets, perfis/OC, sistema).
- **7/7 configs JSON válidas**; JS do frontend passa `node --check`.
- **Frontend (Chromium headless)**: home e seção Aplicativos (`?view=apps`) renderizam, **zero erros de console**, navegação por setas e overlay (tecla O) funcionam. Screenshots: `frontend-home.png`, `frontend-home-overlay.png`, `frontend-apps.png`.
  - Observação visual: hero mostra “Tela 90 Hz” enquanto o preset BOTW verificado é 120 Hz — inconsistência do mock a corrigir.
- **Presets**: BOTW `verified` (Performance, 120 Hz, res 80%), TOTK `candidate`; nenhum `gain_claim`.
- **Apps/Google**: catálogo válido; Play Store → edição Full, degoogle → Lite.
- **Sistema**: suspensão freeze sem matar, chave de cache de shader, rotação de backup mantém 10, OTA bloqueado sem backup verificado e rollback em falha de boot.
- **Overclock (matriz OC1–OC4 × 65/75/79/83/86 °C)**: allow ≤75 °C, downgrade de estágio a 79 °C, rollback Performance stock a 83 °C, abort térmico Balanceado + fan 100% a 86 °C. Bloqueios corretos: bateria 30%, sem carregador, sensor quebrado (fallback Balanceado) e sem opt-in. Detalhe em `simulacoes.txt`.

## Limites honestos (o que isto NÃO prova)
- Nenhum clock, sensor, fan, thermal ou OPP real do Portal foi exercitado — é lógica pura com entradas simuladas.
- Frontend é mock web: não prova launcher Android, HOME role, gamepad físico, lançamento de jogos nem overlay de sistema.
- Emulador Android genérico também não provaria nada disso; só o aparelho, depois do gate fase 0 (backup verificado + firmware stock AYN + restauração confirmada), com A/B câmera fixa.
- Ganho de performance: nenhum medido aqui; promoção de estágio OC continua exigindo ≥2% sustentado em 1% low/GPU ms em 15/30 min no Odin.
