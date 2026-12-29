# Roadmap e riscos

## Fases

0. **Backup e volta:** inventário read-only, backup 3-2-1 verificado, firmware stock oficial da AYN + restauração confirmada. Sem isso, no-go.
1. **Baseline stock:** BOTW/TOTK/emuladores medidos nos modos atuais; inventário de sensores, fan, OPPs e refresh reais.
2. **Lineage oficial limpo:** compilar sem modificação, conferir reprodutibilidade; testar só com gate da fase 0.
3. **Valhalla OS mínima:** frontend, perfis sem overclock, Turnip manager, debloat, OTA assinado.
   Root controlado entra aqui, após o gate: KernelSU preferido/Magisk
   fallback, supervisor único, allowlist, auditoria e rollback ensaiado.
4. **Eficiência:** refresh por jogo, fan curves, background freeze; promover só com A/B.
5. **Ultra (GPU 692 MHz, ou 680 na imagem original):** por jogo, proteção de calor em degraus e sessão sustentada.
6. **Kernel:** somente se medição mostrar gargalo que camada de usuário não resolve.

## Riscos principais

- **Brick/sem volta:** mitigado pelo gate stock + backup; nunca relock sem AVB confirmado.
- **Overclock:** calor, throttle, crash de GPU, artefato, bateria e vida útil. Mitigação: só GPU a 692 MHz, tensão da Qualcomm, bateria ≥20%, fan a 100% durante o calor, degraus de proteção e reprovação permanente após crash.
- **Play Integrity/Google:** alguns apps/jogos podem recusar; edições Lite/Full e aviso claro.
- **Manutenção:** fork exige acompanhar upstream; overlay pequeno e testes automatizados reduzem custo.
- **Build pesado:** Android completo pede máquina forte/CI longo; começar por overlay e apps, não recompilar tudo a cada ajuste.
- **Segurança/root:** root liberado, mas controlado — nada de root script
  genérico ou SELinux permissivo; supervisor pequeno, allowlist
  default-deny, jogo sem `su` direto, auditoria e desativação sem wipe.
  Play Integrity no máximo BASIC com bootloader desbloqueado; banco/
  anti-cheat podem recusar, sem promessa de esconder.

## Decisões pendentes do Ricardo

- Nome final e identidade visual.
- Lite sem Google como padrão ou Full primeiro.
- Se overclock fica só para ele ou entra em build pública depois de validado.
- Publicar repo GitHub: não feito; aguardando confirmação.
