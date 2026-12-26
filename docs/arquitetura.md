# Arquitetura Valhalla OS

## Base

Fork do LineageOS oficial do AYN Odin2 Portal (`odin2portal`), não GammaOS/GSI. Motivo: device tree, kernel e configurações de gamepad específicos do aparelho já existem e são mantidos; GSI herdaria vendor/kernel stock e daria menos controle de fan, thermal e refresh.

O fork começa mínimo: upstream intacto + overlay Valhalla OS. Nada de reescrever device tree no início.

## Camadas

1. **Kernel/device (somente depois de baseline)**
   - Tabelas reais de OPP CPU/GPU lidas do aparelho, nunca chutadas.
   - Nós de fan/thermal mapeados e documentados.
   - Overclock só se existir OPP acima do stock ou se patch de kernel for revisado e medido; na GPU, no máximo a tensão que a Qualcomm define para o clock.

2. **Root controlado + supervisor privilegiado pequeno**
   - Root liberado pelo Ricardo (26/12/2026), execução só após gate
     backup + stock AYN. KernelSU preferido se o kernel for compatível;
     Magisk como fallback; nunca os dois.
   - Único componente privilegiado: `valhalla-supervisor`. Frontend e
     settings pedem; supervisor valida e executa teto CPU/GPU, fan,
     refresh, freeze e Turnip por app.
   - Allowlist default-deny de operações; denylist com shell arbitrário,
     sysfs arbitrário, voltagem v1, relock e SELinux permissivo.
   - Jogo nunca recebe `su` direto: concessão de escopo por jogo,
     confirmada, expirando ao sair/reboot.
   - Watchdog: sensor inválido, crash ou frontend travado ⇒ Balanceado
     stock e revogação até reboot limpo.
   - Auditoria de toda concessão/operação, cadeia de hash, exportável.
   - Detalhe completo em `docs/root-controlado.md`.

3. **ValhallaSettings**
   - Perfis globais e por jogo, calibração/remap herdados do LineageOS quando possível.
   - Mostra temperatura, bateria, fan, refresh e motivo de qualquer rebaixamento.
   - Modo desenvolvedor separado, com confirmação explícita para overclock.

4. **Frontend Valhalla Launcher**
   - Tela inicial exclusiva para jogar: biblioteca, continuar jogando, emuladores, ports e ajustes rápidos.
   - Navegação 100% por gamepad; toque é opcional.
   - Overlay rápido durante o jogo: perfil, refresh, fan, Turnip, temperatura e bateria.

5. **Gerenciador Turnip**
   - Driver Vulkan por app/jogo, versões assinadas/verificadas por hash, rollback em um toque.
   - Padrão seguro: driver do sistema; Turnip experimental nunca vira padrão sem A/B.

6. **OTA e recuperação**
   - Canal estável/teste, pacotes assinados, changelog e rollback de configuração.
   - Build só é instalável depois do gate de backup/restauração stock.
   - Nunca relockar bootloader sem suporte confirmado a chave AVB customizada.

## Edições

- **Lite:** sem Google Apps, frontend + emuladores/ports, foco em eficiência.
- **Full:** Google Apps opcionais instalados pelo usuário, mesma camada gaming.

## Eficiência

Eficiência não é só teto baixo: refresh por jogo (60/90/120/144/165; 40 fps em 120 Hz), congelamento de background durante jogo, debloat reversível, fan curve com histerese para não oscilar, e perfil Eco que prioriza frame time estável em vez de pico de FPS.
