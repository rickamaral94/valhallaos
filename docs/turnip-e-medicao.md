# Turnip por jogo e medição A/B

## Gerenciador Turnip

- Catálogo local de drivers com nome, versão, origem, SHA-256 e compatibilidade Adreno 740.
- Associação por app/jogo; padrão é driver do sistema.
- Troca exige reiniciar o jogo; rollback para o anterior em um toque.
- Driver que crasha é marcado e não volta a ser sugerido para aquele jogo.
- Builds Turnip do Ricardo entram como canal próprio, separados de builds da comunidade.

## Protocolo de medição

Sem medição, sem promessa. Cada perfil/driver é julgado assim:

1. Mesma cena, câmera fixa, mesmo save, brilho e refresh; aparelho frio no início.
2. Janelas alternadas A/B/A/B, descartando aquecimento inicial.
3. Registrar: fps real, 1% low, frame time médio/p95, GPU ms, CPU main/render, draws/passes quando o jogo expõe, temperatura inicial/final, bateria %/hora, fan e ruído percebido.
4. Repetir em cena densa e cena leve; BOTW/TOTK usam o Medir desempenho 60 s já existente.
5. Ganho só conta se passar do ruído entre repetições e não custar temperatura/bateria desproporcional.
6. Overclock: pico de 60 s é só triagem e nunca promove etapa. A decisão é
   sustentada (15 e 30 min), com clocks residentes, tempo em throttle e
   inspeção de artefatos/crashes; ver `docs/perfis-e-overclock.md`.

## Critérios de promoção

- Eco: mesmo 1% low com menos Wh/h ou menos ruído.
- Performance: melhor 1% low/frame time que Balanceado sem throttle precoce.
- Overclock: ganho sustentado ≥2% (1% low ou GPU ms) acima do ruído, sem overvolt, sem crash/artefato e com temperatura dentro dos gates. Ganho só de pico reprova.
- Turnip novo: ganha ou empata com menos glitch; empate com risco não promove.
