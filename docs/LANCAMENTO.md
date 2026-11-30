# Como publicar uma versão

1. Aumente `versionCode` (+1) e `versionName` em `android/build.gradle.kts`.
2. Escreva as notas em `docs/releases/v<versão>.md`.
3. Compile os APKs de release (saem sem assinatura):

   ```powershell
   .\gradlew :android:assembleRelease
   ```

4. Assine com a chave do projeto (pede a senha; na primeira vez, cria a chave):

   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\preparar-lancamento.ps1
   ```

   Os APKs prontos ficam em `android/build/lancamento/`.
5. Commit, tag e push:

   ```powershell
   git tag v<versão>
   git push origin main --tags
   ```

6. No GitHub: **Releases → Draft a new release**, escolha a tag, cole as notas e anexe os APKs.
   (Ou com o GitHub CLI: `gh release create v<versão> --notes-file docs/releases/v<versão>.md android/build/lancamento/*.apk`.)

O app avisa os usuários sozinho (ver "Atualização pelo próprio app" em [ARQUITETURA.md](ARQUITETURA.md)). Por isso:
mantenha os nomes `Snupitube-<versão>-<abi>.apk`, **sempre aumente o `versionCode`** e assine com a mesma chave.

## A chave de assinatura

- Fica em `%USERPROFILE%\.snupitube\snupitube-release.jks`, **fora do repositório** (`*.jks` está no `.gitignore`).
- **Faça backup da chave e da senha.** Sem elas, nenhuma versão nova instala por cima da anterior: os
  usuários teriam que desinstalar (perdendo o histórico do app) e instalar de novo.
- Nunca envie a chave ou a senha para o repositório, issues ou chats.
- O APK de debug usa outro ID (`io.github.zegyylol.snupitube.debug`), então convive com a versão publicada no
  mesmo celular.
