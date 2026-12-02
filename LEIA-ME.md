# TV Mundo: canais generalistas em direto, com Chromecast

App Android (Kotlin + Jetpack Compose + Media3) que junta os canais generalistas de todos os países
com emissão em direto pública, organizados por país, com favoritos, pesquisa e envio para o Chromecast.

## Como gerar o APK

1. Instala o **Android Studio** (versão Ladybug 2024.2 ou mais recente): https://developer.android.com/studio
2. Descompacta este ZIP e, no Android Studio, escolhe **File → Open** e seleciona a pasta `TVMundo`.
3. Espera que o *Gradle sync* termine. Na primeira vez descarrega as dependências e demora alguns minutos.
4. Para instalar diretamente no telemóvel, ativa a *Depuração USB* (Definições → Opções de programador),
   liga o cabo e carrega em **Run ▶**.
5. Para obter o ficheiro APK, usa **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
   Fica em `app/build/outputs/apk/debug/app-debug.apk`. Copia-o para o telemóvel e instala-o
   (é preciso autorizar "instalar apps de origem desconhecida").

Se o Android Studio sugerir atualizar o Android Gradle Plugin ou o Kotlin, podes aceitar.

## Como funciona

- **Origem dos canais:** a lista aberta do projeto [iptv-org](https://github.com/iptv-org/iptv)
  (API em `iptv-org.github.io/api`). A app descarrega `channels.json` e `streams.json`, fica só com
  a categoria `general` (sem conteúdo adulto e sem canais encerrados) e guarda tudo em cache 24h.
- **Leitor:** ExoPlayer (HLS/DASH). Se uma fonte falha, passa automaticamente à seguinte.
- **Chromecast:** botão de Cast no ecrã do canal. Usa o recetor de média por defeito da Google,
  por isso não é preciso registar nada na Google Cast Console.
- **Favoritos:** coração em cada canal; aparecem no topo da lista de países.
- **Ecrã inteiro:** roda o telemóvel para horizontal.

## Limitações

- **Nem todas as fontes funcionam no Chromecast.** O recetor da Google não consegue enviar
  cabeçalhos próprios (Referer/User-Agent), não aceita HTTP simples e exige que o servidor do canal
  autorize leitores externos (CORS). A app marca como "Cast" só as fontes que cumprem as duas
  primeiras condições. A terceira só se sabe quando se tenta. Se falhar, a app tenta outra fonte
  compatível e, se não houver, continua a dar no telemóvel.
- **Geo-bloqueio:** muitos canais só emitem para o próprio país. A app avisa quando a lista
  indica isso, mas não contorna o bloqueio.
- **A lista é comunitária.** O iptv-org reúne ligações que estão publicamente acessíveis e retira-as
  quando os titulares pedem, mas não garante que todas sejam a emissão oficial do próprio canal.
  Se quiseres só fontes oficiais, confirma no site do canal (botão "Site oficial do canal").
- Os canais mudam de endereço com frequência. Usa o botão ↻ para atualizar a lista.

## Personalizar

- **Mais categorias:** em `app/src/main/java/pt/tvmundo/data/ChannelRepository.kt`, altera
  `CATEGORIES = setOf("general")` para, por exemplo, `setOf("general", "news")`.
- **Nome e ícone:** `res/values/strings.xml` e `res/drawable/ic_launcher_foreground.xml`.

## Estrutura

```
app/src/main/java/pt/tvmundo/
├── data/ChannelRepository.kt   download, filtragem e cache da lista
├── data/Models.kt              Channel, Stream, Country
├── data/FavoritesStore.kt      favoritos
├── cast/CastOptionsProvider.kt configuração do Chromecast
├── player/PlaybackManager.kt   alterna entre ExoPlayer (telemóvel) e CastPlayer (Chromecast)
├── player/PlayerActivity.kt    ecrã do canal
└── ui/                         lista de países/canais, pesquisa, tema
```
