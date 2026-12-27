# Modo de gravação: leitura em 26/12/2026 (nada gravado)
- O Odin entra no modo de gravação por `adb reboot bootloader` e responde ao PC.
- Desbloqueado: sim. Partições críticas desbloqueadas: sim. Verificação (verity): ligada.
- Partição ativa: b. As duas (a e b) constam como boas para ligar. Se a "a" liga de verdade, não foi testado.
- vendor_boot_b: 100663296 bytes, igual ao tamanho das imagens em C:\valhalla\stock-ultra.
- Driver no Windows: usb_driver r13 do Google (assinatura válida), escolhido à mão como "Android Bootloader Interface", porque a lista dele não inclui o código do Odin.
- Não testado: gravar e restaurar qualquer partição.
- Falta: firmware original da AYN e procedimento de restauração.

# Ensaio de restauração, 26/12/2026, 23:27 (autorizado, sem o pacote da AYN, só para a vendor_boot_b)
- Gravado vendor_boot_b-original.img (conferido contra o backup) na vendor_boot_b: aceito, 2,4 s. O Android ligou normal, na cópia b, com a GPU de fábrica (máximo 680 MHz), modo 0 e ventoinha 4.
- O aviso sobre "super" no início é uma consulta do programa que o Odin não conhece; não afetou a gravação.
- Limite do ensaio: o conteúdo é igual ao que já estava lá, então ele mostra que o Odin aceita a gravação e liga depois dela, não que os bytes mudaram. Isso só se confirma ao gravar o Ultra e, depois, ao voltar.
- O registro do Android indica desligamento pelo usuário antes da entrada, coerente com entrada pelos botões. Combinação usada: a confirmar.

# Ultra gravado, 26/12/2026, 23:29 (autorizado)
- vendor_boot_b-ultra.img na vendor_boot_b: aceito em 2,4 s; o Android ligou normal na cópia b.
- Tabela da GPU no Odin: 719 680 550 475 401 348 295 220 124. Máximo ao ligar: 719 MHz.
- Entrada no modo de gravação pelos botões, confirmada pelo usuário: ligar + volume para baixo, com o Odin desligado.
- Voltar: gravar vendor_boot_b-original.img na vendor_boot_b pelo modo de gravação.
- Ainda sem medir: estabilidade e ganho a 719 MHz.

# Volta ao original, 26/12/2026, 23:59 (autorizada)
- vendor_boot_b-original.img (igual ao backup) gravado na vendor_boot_b em 2,4 s; o Android ligou normal na cópia b.
- GPU de volta à tabela de fábrica: 680 615 550 475 401 348 295 220 124, máximo 680 MHz. Modo 0 e ventoinha 4.
- A restauração desta parte está comprovada: a tabela mudou com o Ultra e voltou com o original. Vale só para a vendor_boot_b.
