# Valhalla OS UX de console — 26/12/2026

Todos os 8 itens implementados no protótipo, sem flash. Backup + firmware
stock da AYN = gate só de instalação.

| Item | Entrega |
|---|---|
| Compatibilidade | selo verified/candidate/unknown/broken, fallback seguro em cadeia |
| Biblioteca única | dedupe, busca sem acento, favoritos/continuar primeiro |
| Suspensão | máquina de estados freeze/resume, nunca mata sem avisar |
| Saves | versões, pin pré-update, sha256, restauração obrigatória |
| Sistema leve | boot direto frontend, defer/freeze background, orçamento CPU |
| OTA | stable/beta, backup+bateria gates, rollback A/B, promoção 24h |
| Controles | Xbox/Switch/posicional, macro limitada, calibração guiada |
| Ajuda | diagnóstico pt-BR simples, uma ação por vez |

Arquivos: `config/ux.json`, `tools/ux_plan.py`, `tests/test_ux.py`,
`docs/ux-console.md`, frontend (seção Console + busca + drawer),
launcher `model/UxModels.kt` + `UxModelsTest.kt`.

Validação: 53 testes Python OK (0,49 s), stress/fuzz anterior OK, JS
`node --check` OK, 9 configs JSON OK, launcher estrutura OK (23 arquivos).
Limites: sem JDK/SDK (launcher não compilou APK), sem Chromium aqui para
regenerar `frontend/preview.png` (prévia antiga), hardware Odin não
exercitado.
