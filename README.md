# Sky Island

Mod para Minecraft Java Edition 1.21.11 com NeoForge 21.11.48 e Java 21. A Central da Ilha constrói ilhas cilíndricas de 11 camadas. A superfície de terra tem raio de 15 blocos no nível 1 e de 195 no nível 37. A borda externa de tijolos de pedra acrescenta um bloco ao raio, resultando em diâmetros de 33 a 393 blocos. A interface está disponível em português brasileiro e inglês americano.

As edições Forge mantêm releases próprias nas branches `main` (Minecraft 1.19.2), `forge-26.4.1` (Minecraft 26.4.1) e `forge-1.21.11` (Minecraft 1.21.11).

## Instalação

Coloque `Sky-Island-1.21.11-neoforge-1.0.2.jar` na pasta `mods` de uma instância com NeoForge 21.11.48. Use o mesmo JAR no cliente e no servidor dedicado. Para atualizar o mod em um mundo em uso, faça uma cópia primeiro. Esta edição foi feita para mundos do Minecraft 1.21.11. Use o Minecraft 26.4.1 para abrir os mundos salvos naquela versão.

## Central da Ilha

- Fabrique a Central com quatro obsidianas nos cantos, dois tijolos de pedra acima e abaixo do centro, dois lingotes de ferro aos lados e um bloco de redstone no centro. Com comandos habilitados, `/give @s skyisland:island_core` também dá o bloco.
- Posicione a Central onde a superfície deverá ficar. Deixe livres a área circular de 33 blocos de diâmetro e as dez camadas abaixo. A Central começará no nível 0.
- Abra a interface com o botão direito. Insira terra e tijolos de pedra diretamente, com Shift ou por funis. Use **Depositar XP** quando possuir todos os níveis que faltam. A ativação e cada expansão custam 5 níveis de XP. A ativação exige 100 blocos de terra e 25 tijolos de pedra. Cada nível acrescenta 50 terras e 25 tijolos ao próximo custo. Cada slot mostra quanto falta, aceita só essa quantidade e fica colorido quando o material está pronto.
- A Central verifica o terreno e o território. Depois que a verificação liberar o botão, clique em **Ativar Ilha** ou **Expandir Ilha**. Uma expansão regular aumenta o raio em cinco blocos, um bloco por etapa separada por pelo menos 50 ticks. O carregamento de chunks e o limite de blocos por tick podem prolongar uma etapa. Durante a expansão a Central mantém a borda antiga até a etapa final e preserva os blocos e escavações da área antiga.
- No modo Criativo, a Central libera a ativação e a expansão gratuitamente. Em uma ilha ativa, clique com o botão esquerdo para avançar um nível, com o direito para avançar até cinco níveis ou com Shift + clique esquerdo para ir ao nível 37. Um salto prepara todo o destino em uma única vistoria, com um mínimo de 100 ticks (5 segundos a 20 TPS). O carregamento de chunks pode prolongar essa vistoria. A obra continua em anéis e exige confirmação quando encontra obstáculos. O servidor verifica o modo de jogo e o território até a autorização.
- Se houver obstáculos na expansão, a Central mostra os níveis, as dimensões e as contagens por tipo de bloco ou entidade. **Cancelar** volta à Central com os recursos no depósito. **Confirmar Expansão** revalida a área e, com a aprovação atualizada, reserva o custo normal. A construção deixa livres as posições ocupadas por blocos ou entidades, inclusive os que aparecerem durante a obra. As regras de território continuam valendo.
- Para mover a Central, confirme **Desvincular** e quebre o bloco. O item que guarda os recursos contém uma referência de uso único ao armazenamento daquele mundo. Para voltar a gerenciar a ilha, coloque uma Central na coordenada original e pressione **Revincular**.

## Mundo Sky Island

Selecione **Sky Island** na opção de tipo de mundo na criação do mundo. O Minecraft registra o preset personalizado como experimental e exibe um aviso ao criar o mundo. Em servidor dedicado, use `level-type=skyisland:sky_island` em `server.properties` antes de criar um mundo novo. A Central inicial, em **(0, 99, 0)**, começa no nível 1 com os depósitos vazios. O oceano ocupa Y=14 a Y=38. O Nether e o End usam seus geradores Vanilla. A posição e as camadas dos mundos que já existem seguem os dados salvos nesses mundos.

O Overworld de mundos novos usa exclusivamente o bioma **Sky Island**, com o clima de Planícies, água verde (`#4D984F`) e névoa subaquática verde suave (`#3A4F34`). Shaders e pacotes de recursos que substituem a renderização da água podem sobrepor a cor do bioma. Mundos Sky Island criados até a versão 1.0.2 continuam com o bioma salvo, inclusive nos chunks que forem gerados depois da atualização. O Minecraft armazena o bioma no gerador e nos chunks já explorados. A versão 1.0.3 usa os dados salvos para evitar reescrever esses chunks.

O bioma Sky Island procura locais para monstros terrestres a cada 100 ticks (5 segundos a 20 TPS), desde a ilha inicial. A busca de afogados ocorre 30 vezes no mesmo intervalo. A procura usa chunks já carregados e ativos. A dificuldade Pacífico e a regra `doMobSpawning` desativam a geração.

- Durante o dia (ticks 0 a 11999), slimes são os únicos monstros terrestres que nascem naturalmente. Cada slime precisa de 11 × 11 blocos de piso plano de terra ou grama, três camadas desocupadas, céu aberto nas 121 colunas e luz artificial zero. Tetos altos e blocos transparentes também bloqueiam o nascimento. A distância padrão é de 8 a 32 blocos. Cada rodada tem 50% de chance, por padrão, de tentar gerar um grupo de 1 a 2 slimes, sujeito ao limite de quatro vivos na vizinhança de 64 blocos. A chance efetiva é o dobro de `naturalSlimes.probability`, com teto de 100%.
- À noite (ticks 12000 a 23999), nascem zumbis comuns, esqueletos comuns, aranhas comuns e creepers. A distância é de 12 a 32 blocos. Cada rodada tem 70% de chance de tentar gerar um monstro, com pesos 95/100/100/100, nessa ordem. O limite noturno é de oito monstros na vizinhança de 64 blocos. Aplicam-se as regras Vanilla de iluminação, piso e espaço, inclusive em áreas cobertas.
- Afogados podem nascer a qualquer hora em água com luz de bloco zero e luz efetiva de até 7. Cada rodada aquática tem 20% de chance por jogador, com limite local padrão de 30 e teto de 144 afogados vivos carregados no Overworld Sky Island. A busca cobre a água do bioma dentro da distância 3D configurada em relação ao jogador, de 12 a 96 blocos por padrão, inclusive fora da projeção das ilhas. Cada afogado natural tem 1% de chance de nascer com tridente, quando aceita o equipamento.

As mudanças de horário afetam os nascimentos naturais. Geradores, comandos, ovos de invocação, transformações e a divisão de slimes seguem suas próprias regras. Os animais de Planícies, lulas e salmões podem nascer se houver habitat adequado.

Ilhas das versões anteriores conservam seu nível e seu território original ao abrir o mundo. Uma expansão nova parte da área antiga e cresce até as dimensões do próximo nível. A primeira expansão após a atualização pode precisar de mais etapas para alcançar o novo raio. Obras já autorizadas retomam o plano e a reserva gravados. Centrais no nível 33 podem voltar a expandir. Ilhas no nível 37 ou acima conservam suas dimensões e recursos e ficam no limite de expansão.

## Desenvolvimento

Use Java 21 e o Gradle Wrapper 9.5.0. Em Windows, use `gradlew.bat`.

```sh
./gradlew build
./gradlew runGameTestServer
./gradlew -PskyBiomeTests runGameTestServer
./gradlew -PskyCompatibilityTests runGameTestServer
./gradlew runClient
```

O JAR compilado fica em `build/libs/`. Os testes JUnit cobrem custo, geometria e progressão. Os GameTests exercitam as operações em um servidor de teste do NeoForge. Para executar a verificação do JAR em um servidor dedicado já instalado, use uma instância descartável, destinada ao teste de geração e reinicialização, com o JAR em `mods/`, a EULA aceita e o preset configurado:

```sh
python3 scripts/smoke_server.py /caminho/para/servidor-neoforge --world conjunto-de-teste
```

O workflow de CI executa JUnit e GameTests e gera um artefato com o JAR, o SHA-256 e o commit. Publicar uma tag `neoforge-1.21.11-v<versão>` executa as verificações antes de criar uma release.

## Configuração

As opções por mundo ficam em `serverconfig/skyisland-server.toml`. É possível ajustar a entrada por funis, a fila global, o intervalo e o orçamento de blocos e chunks. A capacidade de abastecimento é calculada pela próxima obra. Saldos existentes e excedentes de versões anteriores permanecem disponíveis para uso e retirada.

Para diagnosticar a geração ambiental, defina `ambientSpawns = true` na seção `[diagnostics]` do mesmo arquivo. O log inclui os ciclos de geração, os jogadores elegíveis, as rejeições e as entidades que efetivamente entraram no mundo. A opção vem desativada.

Em `[naturalSlimes]`, ajuste `minimumPlayerDistance` entre 0 e 128 blocos, `probability` entre 0 e 1 e `minGroupSize` e `maxGroupSize` entre 1 e 2. Se o mínimo superar o máximo, o jogo usa o máximo para ambos. A tag de blocos `skyisland:slime_spawnable_on` define as superfícies permitidas.

Em `[naturalDrowned]`, ajuste `probability`, `localLimit`, `minimumPlayerDistance` e `maximumSearchDistance`. A probabilidade configurada se aplica a cada uma das 30 rodadas aquáticas por intervalo de 100 ticks. O limite local efetivo é dez vezes o valor base de `localLimit`, até 144, inclusive em mundos existentes. Uma probabilidade de 0 ou um alcance máximo que não excede a distância mínima desativa a tentativa aquática.

### Variantes de outros mods

O Sky Island identifica entidades registradas que herdam de `Slime` ou `Drowned`. Cubos de magma ficam fora da detecção automática. A identificação é refeita após recarregar os datapacks ou a configuração do servidor.

- Para adicionar uma variante sem essa herança, inclua seu ID em `data/skyisland/tags/entity_type/slime_variants.json` ou `drowned_variants.json` num datapack. Use `excluded_spawn_variants.json` para retirar uma variante da seleção automática.
- Para incluir uma variante ou ajustar sua raridade sem um datapack, use `variants = ["outromod:entidade=5"]` em `[naturalSlimes]` ou `[naturalDrowned]`. O peso é relativo a 100 para a criatura Vanilla. Sem ajuste, o mod usa o menor peso positivo registrado para a variante nos biomas, ou 5 se ela não constar de nenhuma lista. Peso 0 desativa a seleção da entidade no Sky Island.
- Afogados que herdam de `Drowned` ou estão na tag `skyisland:trident_users` podem receber um tridente se a mão principal estiver livre. Tridentes produzidos pelo equipamento inicial da variante também passam pelo sorteio de 1%. Itens exclusivos das variantes e probabilidades de drop são preservados.

As variantes compartilham a taxa e os limites da família. A geração verifica as regras registradas pela entidade e os eventos do NeoForge. Quando uma regra delega ao teste Vanilla de slime ou afogado, o Sky Island aplica seu próprio habitat nessa etapa. Uma variante que exige outro bioma ou uma condição própria continua sujeita a essa restrição. Sistemas que inserem entidades diretamente ou usam uma causa diferente de `NATURAL` podem precisar de integração específica. Os GameTests de compatibilidade usam um mod NeoForge separado que registra variantes por herança e por tag.

A proteção usa os eventos do NeoForge para quebra, explosões e destruição por entidades. Comandos administrativos podem alterar blocos e a proteção de outros mods depende de respeitarem esses hooks. O mod registra a autoria da borda em SavedData e acompanha as alterações de blocos pelo Minecraft em chunks carregados, inclusive para atualizar a prévia da expansão.
