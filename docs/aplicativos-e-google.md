# Aplicativos e serviços Google na Valhalla OS

## Resposta curta

Sim: a Valhalla OS terá uma seção **Aplicativos** estilo SteamOS. A tela inicial
continua sendo de jogos, mas Chrome/navegador, arquivos, lojas, mídia,
ferramentas e Configurações Android ficam a um toque, com navegação completa
por controle. Também haverá **Todos os aplicativos**, pesquisável, para
qualquer app Android instalado.

O catálogo do protótipo está em `config/apps.json`; a política de edições
Google está em `config/google-services.json`; validação e recomendação
dry-run em `tools/apps_plan.py`.

## Seção Aplicativos

Categorias previstas:

- **Internet:** Chrome/navegador e Downloads.
- **Arquivos:** Arquivos (interno, SD e USB) e Armazenamento.
- **Lojas e atualizações:** Play Store quando houver Google real, F-Droid,
  Obtainium e Atualizações Valhalla OS.
- **Mídia:** galeria, música e apps de vídeo/streaming do usuário.
- **Ferramentas:** Gerenciador Turnip, Medir desempenho, Backup de saves e
  terminal opcional oculto por padrão.
- **Sistema:** Configurações Android, Configurações Valhalla OS e Todos os
  aplicativos.

Regras de UX:

- Jogos continuam sendo a home; aplicativos não poluem o caminho principal.
- Qualquer app pode ser fixado na home.
- Cada app pode ter perfil e refresh próprios; ao sair, volta o padrão
  global. Navegador e mídia usam Balanceado/60 Hz por padrão; ferramentas
  leves usam Eco/60 Hz.
- Busca e grade completa funcionam por D-pad, A confirma e B volta.
- Ferramentas avançadas ficam ocultas até serem ativadas, sem root automático.

## Google: três edições, escolha na instalação

LineageOS não embute os apps proprietários do Google por licenciamento. Na
Valhalla OS, a decisão é de **edição de instalação**, não um interruptor seguro
depois do primeiro boot. Trocar de edição pode exigir backup, reset e
reinstalação. O pacote precisa ser compatível com a versão Android/ARM64 e
seguir o guia da build; em LineageOS, Google Apps entram na instalação,
antes do primeiro boot.

| Edição | Play Store | Login/push Google | Compatibilidade | Custo/risco |
|---|---|---|---|---|
| **Full — Google real** | Sim | Sim | Melhor disponível | Mais processos/telemetria; depende de add-on GApps compatível |
| **Lite — sem Google** | Não | Não | Jogos/ports/emuladores e apps abertos | Apps dependentes de GMS podem falhar |
| **microG experimental** | Não equivalente | Parcial | Parcial e mutável | Signature spoofing, workarounds frágeis, mais suporte |

### Full

É a edição para quem quer **Play Store, Chrome pela loja, login Google,
sincronização, push FCM, licenças e compras no app** com a maior chance de
funcionar. O navegador padrão pode ser o Chrome instalado pelo usuário, e a
seção Aplicativos mostra a Play Store normalmente.

Limite importante: Google real **não certifica a Valhalla OS**. Play Integrity
continua sem garantia de `MEETS_DEVICE_INTEGRITY` ou
`MEETS_STRONG_INTEGRITY` numa ROM custom, especialmente com bootloader
desbloqueado ou imagem não certificada pelo Google. Bancos, pagamentos,
streaming em alta qualidade e anti-cheat podem recusar ou limitar recursos.
Não usaremos spoofing de fingerprint/Integrity como recurso oficial.

### Lite

É o **padrão recomendado do projeto**: imagem limpa, sem Google, foco em
jogos, eficiência e previsibilidade. A seção Aplicativos continua completa
com navegador aberto, arquivos, mídia, ferramentas e configurações; lojas
são F-Droid, Obtainium e APKs verificados pelo usuário.

O preço é compatibilidade: sem Play Store, sem login/push/sincronização
Google e apps que dependem de Play Services podem não abrir, não notificar
ou não validar licença/compra.

### microG

microG reimplementa parte das APIs do Play Services e pode fazer alguns apps
dependentes de GMS funcionarem, incluindo parte de push/localização/login.
Não é Google real, não equivale à Play Store e não garante Play Integrity
Device/Strong; no máximo, alguns cenários alcançam atestação básica.

Para funcionar como substituto, a ROM precisa permitir **signature spoofing**
restrito ao pacote oficial do microG. Isso enfraquece uma fronteira de
verificação de assinatura se for mal restringido. Workarounds para Play
Store/Integrity podem quebrar quando o Google muda regras. Por isso microG
fica como **edição experimental opt-in**, não padrão e não promessa de
compatibilidade.

## Padrão recomendado

- **Padrão da Valhalla OS:** Lite, porque o aparelho é um console de jogos e a
  camada precisa ser leve, auditável e sem dependência proprietária.
- **Para o Ricardo, se Play Store/Chrome/login Google forem requisitos:**
  Full. É a única edição que entrega a experiência Google normal, ainda sem
  garantia de Play Integrity forte.
- **microG:** só para quem quer de-Google aceitando compatibilidade parcial
  e manutenção experimental.

Antes de qualquer edição existir no aparelho, continuam valendo os gates da
fase 0: backup verificado, firmware stock oficial da AYN e restauração
confirmada. Nada neste documento autoriza flash.

## Validação do protótipo

```bash
python3 tools/apps_plan.py validate
python3 tools/apps_plan.py recommend --needs-play-store
python3 -m unittest discover -s tests -v
```
