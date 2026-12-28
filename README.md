# Alerta Velocidade

App Android simples, para uso pessoal: mostra a velocidade atual pelo GPS e toca um alarme + vibra quando você passa do limite que escolheu. Continua funcionando com a tela apagada (fica uma notificação enquanto está monitorando).

## Como baixar o APK

1. No GitHub, abra a aba **Actions** do repositório.
2. Clique na execução mais recente de **Gerar APK** (com ✓ verde).
3. Em **Artifacts**, baixe **AlertaVelocidade-apk** (vem em .zip; dentro está o `app-release.apk`).
4. No celular, abra o APK e permita "instalar apps desta fonte".

## Como usar

### Manual
- Ajuste o limite com **−** / **+** (de 5 em 5 km/h).
- Toque em **Iniciar manual** e aceite as permissões de localização e notificação.
- Na velocidade limite ou acima: tela vermelha, alarme e vibração a cada 3 segundos.
- Toque em **Parar manual** para encerrar.

### Automático por trechos
- Em **Meus trechos**, cadastre: nome, coordenada de **início**, coordenada de **fim** e o limite.
  - Coordenada: no Google Maps, toque e segure no ponto da rua e copie os números
    (ex.: `-23.550520, -46.633308`). Ou, estando no local, toque em **Usar minha posição atual**.
- Ligue a chave **Alerta automático nos trechos** e escolha **Permitir o tempo todo** na localização.
- Ao passar pelo **início** (ex.: entrada do condomínio): bipes subindo + vibração, e o limite do trecho passa a valer,
  por onde quer que você ande depois.
- Ao passar pelo **fim** (ex.: saída do condomínio): bipes descendo + vibração longa, e o alerta do trecho desliga.
  Depois de sair, o trecho só liga de novo quando você se afastar uns 150 m da portaria.
- Segurança: se ficar a mais de 3 km do início sem passar pelo fim, o trecho desliga sozinho.
- Se o celular reiniciar dentro do trecho, ele continua ativo.
- Com a chave ligada, o app começa sozinho quando o celular é ligado.
- **Encerrar trecho agora** (na tela ou na notificação) desliga o trecho na hora.

## Som
- Toca sempre no **alto-falante do celular** (mesmo com o Bluetooth do carro conectado),
  no **volume de alarme** do celular, do jeito que você deixar (o app não mexe no volume).
- Com o app aberto, os **botões de volume** do celular ajustam esse volume.
- Botão **Testar som**: toca entrada, alerta e saída em sequência.
- Se estiver em "Não perturbe", o Android pode bloquear o som; a vibração continua.

## Chave de assinatura

O APK é assinado com uma chave própria, guardada nos Secrets do GitHub
(Settings → Secrets and variables → Actions): `KEYSTORE_BASE64` e
`KEYSTORE_PASSWORD`. Guarde também uma cópia da chave fora do GitHub:
sem ela não dá para instalar atualizações por cima da versão instalada.
