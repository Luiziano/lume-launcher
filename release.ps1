# Lança uma nova versão da Lume.  Uso:  .\release.ps1 1.0.1
param([Parameter(Mandatory)][string]$Version)
$ErrorActionPreference = "Stop"
git push origin HEAD
git tag "v$Version"
git push origin "v$Version"
Write-Host "Versão $Version enviada. Em ~3 minutos o GitHub publica o APK e o celular mostra 'Atualizar'."
