# Frontend exclusivo Valhalla Launcher

## Princípio

Ligou, jogou. A primeira tela é biblioteca e “continuar”, não grade de apps Android.

## Tela inicial

- **Continuar jogando:** último jogo grande, com perfil, Turnip, refresh e tempo de sessão.
- **Biblioteca:** ports, emuladores e jogos Android numa grade só, capas grandes, busca por gamepad/teclado.
- **Coleções:** Favoritos, Ports, Emuladores, Leves/Eco, Pesados/Performance.
- **Barra de estado:** bateria, temperatura, fan, perfil ativo, refresh e relógio — sem poluir.
- **Ajustes rápidos:** perfil, fan, refresh, brilho, Turnip e modo avião/Wi-Fi.

## Por jogo

Cada jogo guarda: perfil, refresh, driver Turnip, layout de botões, fan curve preferida, capa e notas de medição. Ao sair, tudo volta ao padrão global.

## Overlay durante o jogo

Botão dedicado abre painel lateral: FPS/frame time, CPU/GPU, temperatura, bateria, perfil, refresh e troca de Turnip com aviso de reiniciar o jogo. Nada de overlay pesado rodando sempre; telemetria detalhada é opt-in.

## Identidade visual

Direção visual estilo Steam Deck / Big Picture (pedido do Ricardo em 26/12/2026, após rejeitar o primeiro mock): azul-marinho profundo, hero grande de "continuar jogando" com botão Jogar verde, barra superior com perfil/bateria/Wi-Fi/relógio, trilho lateral de ícones, fileira de recentes e grade de biblioteca com capas retrato, painel lateral de detalhes por jogo (perfil, refresh, Turnip) e rodapé com botões A/B/X/Y. Capas são placeholders gerados em CSS, sem assets copiados. Mock navegável em `frontend/index.html`, prévia em `frontend/preview.png` (visual apenas, sem integração com Android).

**Launcher real, desde a 0.5.0:** quase preto (OLED), com a luz do jogo
selecionado no fundo; seções em abas no topo com LB/RB, no lugar do trilho
lateral; prateleira horizontal com o último jogo largo e os recentes; grade de
capas sem moldura; foco com anel branco e leve aumento. Referências: SteamOS e
modo Xbox do Windows, sem copiar assets. O mock HTML não acompanha essa mudança.

## Acessibilidade e controle

- Navegação completa por D-pad/analógico, A confirma, B volta, gatilhos trocam coleção.
- Foco nunca some; animações curtas e desativáveis.
- Texto mínimo legível; nada de informação só por cor.

## Melhorias integradas (26/12/2026)

Hero e painel mostram o selo do preset (✓ verificado / ◐ candidato),
botões Suspender/Retomar e Overlay (tecla O no mock, valores rotulados
MOCK), e o painel lista cache de shader, backup de save, suspensão e
OTA/rollback. Detalhes em `docs/melhorias.md`.


## Aplicativos e Google (26/12/2026)

A barra superior e o trilho lateral ganharam **Aplicativos** (RB no controle,
tecla 2 no mock; LB/tecla 1 volta aos jogos). A tela segue o desenho SteamOS:
hero explicando as edições Google e grades por categoria — Internet
(Chrome/navegador), Arquivos, Lojas e atualizações, Mídia, Ferramentas e
Sistema (Configurações Android e Todos os aplicativos). Cards são focáveis
por D-pad e abrem em mock com perfil/refresh do app.

As edições **Full — Google real**, **Lite — sem Google** (padrão) e
**microG experimental** aparecem na própria tela, com aviso de que Play
Integrity Device/Strong não é garantido em ROM custom. Detalhes e padrão
recomendado em `docs/aplicativos-e-google.md`.
