# Instala o Valhalla OS num Odin 2 Portal que já está rodando a LineageOS
# oficial da versão indicada em build.txt. Aberto pelo instalar.bat.
# Mesmas travas do instalar.sh.
param([string]$Etapa = "")
Set-Location -LiteralPath $PSScriptRoot
$env:PATH = "$PSScriptRoot\platform-tools;$env:PATH"

function Parar($motivo) {
    Write-Host "`nPAROU: $motivo" -ForegroundColor Red
    exit 1
}
# Through cmd: Windows PowerShell treats anything on stderr as an error.
function Rodar($linha) { cmd /c "$linha 2>&1" | ForEach-Object { "$_".Trim() } }
function Prop($nome) { "$(Rodar "adb shell getprop $nome")".Trim() }
function Var($nome) {
    foreach ($l in Rodar "fastboot getvar $nome") { if ($l -match "^${nome}:\s*(\S+)") { return $Matches[1] } }
}

$etapas = [ordered]@{
    "sistema"      = @("system_ext=system_ext.img")
    "gpu"          = @("vendor_boot=vendor_boot-692.img")
    "gpu-volta"    = @("vendor_boot=vendor_boot-original.img")
    "controle"     = @("vendor_dlkm=vendor_dlkm-controle.img")
    "controle-volta" = @("vendor_dlkm=vendor_dlkm-original.img")
}
if (-not $Etapa) {
    Write-Host "Valhalla OS - Odin 2 Portal`n"
    Write-Host "  1  Launcher e serviço de energia"
    Write-Host "  2  GPU a 692 MHz, só no Ultra (depois do 1)"
    Write-Host "  3  Voltar a GPU ao original"
    Write-Host "  4  Controle embutido com metade da espera"
    Write-Host "  5  Voltar o controle ao original`n"
    $Etapa = @{ "1" = "sistema"; "2" = "gpu"; "3" = "gpu-volta"; "4" = "controle"; "5" = "controle-volta" }["$(Read-Host 'Número')".Trim()]
}
if (-not $Etapa -or -not $etapas.Contains($Etapa)) { Parar "opção inválida; nada foi gravado" }

foreach ($programa in "adb", "fastboot") {
    if (-not (Get-Command $programa -ErrorAction SilentlyContinue)) {
        Parar "falta o $programa. Baixe o 'SDK Platform-Tools' do Google e extraia a pasta platform-tools aqui dentro."
    }
}

Write-Host "`nVocê tem, neste momento, o backup dos seus arquivos E o firmware original"
Write-Host "da AYN para o Odin 2 PORTAL, com o procedimento de restauração?"
if ("$(Read-Host 'Digite TENHO para continuar')".Trim() -cne "TENHO") { Parar "sem isso não há instalação. Veja LEIA-ME.md." }

Write-Host "`nConferindo os arquivos..."
$somas = @{}
foreach ($l in Get-Content SHA256SUMS) { $soma, $nome = $l -split "\s+", 2; $somas[$nome] = $soma }
foreach ($item in $etapas[$Etapa]) {
    $nome = $item.Split("=")[1]
    if (-not (Test-Path $nome) -or (Get-FileHash $nome -Algorithm SHA256).Hash -ne $somas[$nome]) {
        Parar "$nome falta ou está corrompido. Extraia o pacote de novo."
    }
}

if ("$(Rodar 'adb get-state' | Select-Object -Last 1)" -ne "device") {
    Parar "ligue o Odin na LineageOS, conecte o cabo e aceite a depuração USB na tela dele"
}
$versao = (Get-Content build.txt | Select-Object -First 1).Trim()
if ((Prop "ro.product.device") -ne "odin2portal") { Parar "este aparelho não é um Odin 2 Portal com LineageOS" }
if ((Prop "ro.system_ext.build.version.incremental") -ne $versao) {
    Parar "a LineageOS instalada não é a versão $versao, para a qual este pacote foi feito"
}
$google = if (Rodar "adb shell pm path com.google.android.gsf" | Where-Object { $_ -match "^package:" }) { "sim" } else { "nao" }
$noPacote = (Get-Content google.txt | Select-Object -First 1).Trim()
if ($google -ne $noPacote) {
    Parar "Play Store no aparelho: $google; no pacote: $noPacote. Precisam ser iguais, senão a Play Store para de funcionar"
}
if ($Etapa -eq "gpu" -and -not (Rodar "adb shell pm list features" | Where-Object { $_ -eq "feature:org.valhallaos.supervisor" })) {
    Parar "instale primeiro a opção 1 e confira que o Odin liga"
}
$bateria = 0
foreach ($l in Rodar "adb shell dumpsys battery") { if ($l -match "^level: (\d+)") { $bateria = [int]$Matches[1] } }
if ($bateria -lt 50) { Parar "carregue a bateria até 50%" }

Write-Host "Reiniciando o Odin no modo de gravação..."
Rodar "adb reboot fastboot" | Out-Null
$espera = if ($env:VALHALLA_ESPERA) { [int]$env:VALHALLA_ESPERA } else { 90 }
$fim = (Get-Date).AddSeconds($espera)
while (-not (Rodar "fastboot devices" | Where-Object { $_ -match "\sfastboot" })) {
    if ((Get-Date) -gt $fim) {
        Parar ("o Windows não encontrou o Odin no modo de gravação; nada foi gravado.`n" +
            "Costuma ser o driver: veja 'Driver no Windows' no LEIA-ME.md.`n" +
            "Para sair, escolha 'Reboot system now' na tela do Odin.")
    }
    Start-Sleep -Seconds 2
}
if ((Var "is-userspace") -ne "yes") { Parar "o Odin não entrou no fastbootd; nada foi gravado" }
if ((Var "product") -ne "odin2portal") { Parar "aparelho inesperado; nada foi gravado" }
if ((Var "snapshot-update-status") -ne "none") {
    Parar "há uma atualização pendente. Ligue o Odin, espere alguns minutos e tente de novo"
}

Write-Host "Gravando. NÃO desconecte o cabo."
foreach ($item in $etapas[$Etapa]) {
    $particao, $arquivo = $item.Split("=")
    & fastboot flash $particao $arquivo
    if ($LASTEXITCODE -ne 0) {
        Parar "falha ao gravar $particao. NÃO reinicie o Odin. Troque o cabo ou a porta USB e rode nesta pasta: fastboot flash $particao $arquivo"
    }
}
& fastboot reboot
Write-Host "`nGravado. A primeira inicialização pode demorar alguns minutos." -ForegroundColor Green
