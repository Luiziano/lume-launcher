# Lume — launcher minimalista com IA

Launcher Android focado no dia a dia, com assistente de IA (Gemini) embutido.

## O que tem (v1)
- Tela inicial minimalista: relógio, data, saudação e apps favoritos
- Lista de apps com busca (deslize para cima). Segure um app para fixar, ver informações ou desinstalar
- Chat com a IA Lume, por texto ou voz, que **lembra de coisas sobre você** (salvas no banco local)
- Login com um toque, usando as contas Google que já estão no celular
- Atualização automática pelo GitHub Releases: aparece "Nova versão" com o botão **Atualizar**

## Como lançar uma atualização
```powershell
.\release.ps1 1.0.1
```
O GitHub Actions compila o APK assinado com a mesma chave e publica no Releases.

## Chave de assinatura
Fica fora do repositório, em `%USERPROFILE%\.lume-launcher\` (faça backup!).
No GitHub ela está nos *Secrets* do repositório. Sem ela não é possível atualizar o app por cima.

## Próximas ideias
Tarefas e lembretes · Agenda Google e resumo do dia · Hábitos · Gastos · Notas · Modo foco · Sincronização na nuvem (Firebase)
