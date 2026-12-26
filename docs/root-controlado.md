# Root controlado — Valhalla OS

Ricardo liberou root no projeto (26/12/2026). Liberação de desenho não é
execução: **nenhum root, unlock ou flash antes do gate** — backup verificado
+ firmware stock oficial da AYN + procedimento de restauração confirmado.

## Decisão

Root existe para a Valhalla OS controlar clock, fan, refresh, freeze e Turnip
por jogo. Não existe para dar `su` genérico a apps e jogos.

- **Preferido: KernelSU**, se o kernel Lineage do Portal for GKI/KMI
  compatível ou integrável de forma mantível. Motivo: controle no kernel e
  App Profile por app (UID, capabilities, contexto SELinux), módulos
  desmontados para apps sem root por padrão.
- **Fallback: Magisk**, se o kernel não servir ao KernelSU. Patch de
  boot/init_boot, suporte mais amplo, Zygisk integrado — mas concessão é
  binária por app, sem limite fino nativo.
- Nunca os dois ativos. Manager e módulos fixados por SHA-256; módulo sem
  hash/assinatura conhecida não instala. Zygisk desligado por padrão.

## Supervisor privilegiado

Um único componente, `valhalla-supervisor`, recebe privilégio. Frontend e
ValhallaSettings apenas *pedem*; quem executa é o supervisor, validando:

- allowlist fechada de operações: teto CPU/GPU, curva de fan, refresh,
  leitura térmica, freeze de background, bind-mount Turnip por app;
- denylist explícita: shell arbitrário, escrita arbitrária em sysfs,
  voltagem (v1), relock de bootloader, SELinux permissivo, desligar
  proteção térmica;
- SELinux enforcing sempre; nada de “run script as root” da stock;
- watchdog: sensor inválido, crash ou frontend travado ⇒ volta ao
  Balanceado stock, fan segura e revoga operação privilegiada até reboot
  limpo.

Na ROM esse componente é o serviço `valhallad`, sem precisar de KernelSU nem
Magisk (`supervisor-no-sistema.md`). Freeze e Turnip ainda não existem nele.

## Allowlist e por jogo

- Default deny. Só supervisor (sistema), launcher e ValhallaSettings (só pedem)
  nascem na lista.
- Jogo nunca recebe `su` direto. Concessão por jogo é de *escopo*:
  `none` (padrão), `profile_only`, `turnip_only` ou
  `profile_and_turnip`, confirmada pelo Ricardo na tela, expirando ao sair
  do jogo ou no reboot.
- Concessão temporária manual: máximo 15 minutos, com aviso visível.

## Auditoria

Toda concessão e operação privilegiada é registrada: timestamp, pacote,
UID, operação, jogo, valor antigo/novo, resultado e motivo. Log local com
cadeia de hash (adulteração detectável), exportável, retenção de 90 dias.
É esse log que alimenta o A/B: sem registro, sem promoção de preset/OC.

## Rollback

- Imagens boot/init_boot stock guardadas com checksum antes de qualquer
  patch.
- Desativar root sem wipe; safe mode remove módulos problemáticos.
- OTA não preserva root por padrão: reinstalar é ato consciente, após OTA
  assinado e backup verificado.
- Volta completa = firmware stock oficial da AYN, pelo procedimento dela.

## Riscos honestos

- **Play Integrity:** bootloader desbloqueado ⇒ no máximo BASIC; DEVICE e
  STRONG não são prometidos por nenhum root manager. Banco, pagamento,
  streaming HD e anti-cheat podem recusar. Sem keybox spoofing e sem módulo
  de esconder por padrão — isso é frágil e fora do desenho.
- **Segurança:** root amplia superfície; por isso allowlist, supervisor
  pequeno, SELinux enforcing e auditoria. App com root concedido pode
  comprometer o aparelho inteiro — conceder é decisão do Ricardo, registrada.
- **Brick:** patch de boot/kernel errado pode impedir boot; mitigado pelo
  gate stock + imagens originais + slot A/B.
- **Garantia:** unlock/root pode afetar garantia; pergunta já incluída no
  e-mail à AYN.

## Gate de execução

Só depois de: backup 3-2-1 verificado, pacote stock da AYN em mãos,
restauração ensaiada no papel, baseline medida. Aí sim, em sessão guiada
com o Ricardo, um passo por vez.
