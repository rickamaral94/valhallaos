# Ferramentas de jogo (0.8.0): situação em 26/12/2026

## Construído
- Painel de FPS: simples ou completo, por jogo.
- Curva da ventoinha: 5 pontos, em Energia. Nunca esfria menos que a original.
- Turbo: A, B, X, Y, LB, RB, LT, RT, de 8 a 30 apertos por segundo.
- Toque mapeado: editor sobre o jogo; botões e os dois analógicos.
- TV: espelhar ou abrir direto na TV; apagar a tela do Odin; atalho para transmitir.

## Conferido no PC
- Os dois serviços compilam para o Odin sem avisos.
- O launcher compila e gera APK, com bibliotecas mais novas que as fixadas no projeto.
- 8 de 10 grupos de testes Python passaram. Os 2 restantes falham igual na versão
  anterior: foram feitos para Linux e não rodam direito no Windows.

## Ainda não testado
- Testes dos serviços: compilam, mas não foram executados.
- Testes automáticos do launcher: não rodaram (faltam bibliotecas no PC).
- Regras de segurança novas: não passaram pelo compilador do Android.
- Nada rodou no Odin. Nenhum ganho ou atraso foi medido.
- Pacote de instalação novo: ainda não montado; o teste4 não tem estas funções.

## Limites
- No sistema original da AYN, o painel mostra só a bateria; FPS, curva, turbo,
  toque e tela apagada precisam da ROM Valhalla.
- Toque mapeado não funciona com o jogo aberto direto na TV; use espelhar.
- Turbo e toque automático podem ser proibidos em jogos online.
