# Valhalla OS sobre o LineageOS do Odin 2 Portal

O que esta pasta acrescenta à ROM `lineage_odin2portal`:

| Peça | Papel |
|---|---|
| `valhallad` (`../supervisor`) | serviço do sistema que aplica os modos de energia |
| `ValhallaLauncher` (`../android/launcher`) | tela inicial; pede os modos ao serviço |
| `org.valhallaos.supervisor.xml` | avisa o launcher de que os modos são reais |
| `sepolicy/` | só o launcher fala com o serviço; o serviço só alcança CPU, GPU, ventoinha e sensores |
| GPU a 719 MHz (`../kernel/for-galaxy`) | nível usado pelo modo Ultra |

O Launcher3 continua instalado: é ele que desenha os aplicativos recentes.

**Estado:** o serviço compila para arm64 e a política SELinux completa compila,
em `user` e `userdebug`, com as fontes de `lineage-24.0`. **A ROM inteira ainda
não foi compilada e nada rodou no aparelho.**

## Antes de tudo

Sem pacote stock oficial da AYN + procedimento de restauração confirmado +
backup verificado, **não há flash**. Por isso a árvore se recusa a compilar com
o Valhalla enquanto quem compila não declarar
`VALHALLA_RESTORE_CONFIRMED=true`.

## Compilar

Num PC Linux que já compile o LineageOS (cerca de 300 GB livres), seguindo o
guia oficial da LineageOS para `odin2portal` até o `breakfast` funcionar:

```bash
# 1. trazer este repositório para vendor/valhalla
mkdir -p .repo/local_manifests
curl -Lo .repo/local_manifests/valhalla.xml \
  https://raw.githubusercontent.com/rickamaral94/valhallaos/main/rom/local_manifests/valhalla.xml
repo sync vendor/valhalla

# 2. gerar o launcher (JDK 17 + Android SDK 35)
(cd vendor/valhalla/android/launcher && gradle :app:assembleRelease)

# 3. ligar tudo; pode repetir depois de um repo sync
vendor/valhalla/rom/setup.sh

# 4. só com backup e stock da AYN confirmados
export VALHALLA_RESTORE_CONFIRMED=true
source build/envsetup.sh
breakfast odin2portal
mka bacon
```

`setup.sh` só mexe na árvore. Se um patch não servir na versão baixada, ele
recusa antes de mudar qualquer arquivo.

## Conferir a política SELinux sem compilar a ROM

```bash
python3 rom/check_sepolicy.py <pasta com os repositórios LineageOS>
```

Precisa de `m4` e `checkpolicy` 3.8 ou mais novo. Os repositórios estão
listados no próprio script.
