# Changelog

## 1.0.5 — Minecraft 1.21.11 / NeoForge

- Afogados naturais e suas variantes só nascem em Y=50 ou abaixo no bioma Sky Island.
- A tradução pt-BR do nome do bioma passa a ser Ilha Flutuante.

## 1.0.4 — Minecraft 1.21.11 / NeoForge

- Slimes naturais exigem céu aberto nas 121 colunas da clareira. Vidro e coberturas altas bloqueiam o spawn, inclusive longe do centro.
- Afogados passam de 15 para 30 rodadas por 100 ticks. O limite local padrão passa a 30 e o teto global a 144.
- Variantes de outros mods entram nas famílias de slimes e afogados por herança, tags ou configuração. As famílias compartilham tentativas e limites. Afogados compatíveis mantêm o sorteio de 1% para tridente.

## 1.0.3 — Minecraft 1.21.11 / NeoForge

- Cada slime natural precisa de uma clareira plana de 11 × 11 sobre terra ou grama, com três camadas livres. Plantações, tochas e outros objetos na área impedem o nascimento.
- Afogados passam de 3 para 15 rodadas por 100 ticks. O limite local padrão passa de 3 para 15, com teto global de 72.
- Cada afogado natural do Sky Island tem 1% de chance de nascer com tridente. O Minecraft continua aplicando os encantamentos e as regras de drops de equipamento.

## 1.0.2 — Minecraft 1.21.11 / NeoForge

- O botão Expandir Ilha no Criativo oferece +1 nível no clique esquerdo, até +5 no clique direito e nível 37 com Shift + clique esquerdo. O tooltip mostra os atalhos.
- Os saltos usam uma vistoria para todo o destino e mantêm as proteções, a construção gradual e a retomada após salvar.

## 1.0.1 — Minecraft 1.21.11 / NeoForge

- Triplica as rodadas de geração natural dos afogados. A chance configurada é aplicada três vezes a cada 100 ticks.
- Estende a busca aquática à distância 3D configurada em relação ao jogador, inclusive no oceano aberto longe das ilhas. Os limites de população, as verificações de iluminação e a busca em chunks ativos continuam valendo.

## 1.0.0 — Minecraft 1.21.11 / NeoForge

- Primeira edição para NeoForge 21.11.48 e Java 21, com JAR e release próprios. Derivada da edição Forge 1.21.11.
- A Central usa o registro de menus, texturas e pacotes do NeoForge. A entrada por funil usa transações, de modo que transferências abortadas devolvem a capacidade reservada e o saldo só é persistido após a confirmação.
- Mantém os identificadores da Central, do bioma, do preset e dos dados da ilha. Os GameTests usam os mesmos cenários e verificam também a reversão de transferências de materiais.

## Minecraft 1.21.11 / Sky Island 1.0.0

- Primeira versão para Forge 61.2.6 e Java 21, baseada no Sky Island 1.0.1 para Minecraft 26.4.1.
- A Central conserva suas texturas, seus rótulos sem sombra, o armazenamento, a prévia de obstáculos e a expansão gradual até o nível 37.
- O mundo Sky Island mantém seu bioma, a água verde, a ilha inicial e as taxas de geração de slimes, monstros noturnos e Afogados.

## Minecraft 26.4.1 / Sky Island 1.0.1

- Os rótulos da Central da Ilha agora usam a fonte padrão sem sombra sobre o fundo claro, como nos inventários do Minecraft. As posições, os tamanhos e as cores foram preservados.

## Minecraft 26.4.1 / Sky Island 1.0.0

- Primeira versão da branch `forge-26.4.1`, com Forge 68.0.1 e Java 25. A base funcional é o Sky Island 1.0.14 para Minecraft 1.19.2.
- A Central mantém seu identificador, o armazenamento, a progressão até o Lv. 37 e a confirmação de obstáculos. Os registros, as telas e os pacotes usam as APIs do Forge 68.0.1 e do Minecraft 26.4.1.
- O preset, o bioma, a receita, a persistência, o carregamento de chunks e os testes foram ajustados aos formatos atuais. O arquivo de dados do Sky Island 1.19.2 pode ser importado no primeiro carregamento de uma cópia do mundo.

## 1.0.14

- Afogados podem nascer em água escura no bioma Sky Island a qualquer hora, inclusive no oceano abaixo da ilha inicial. A busca aquática tem frequência, alcance e limite próprios.
- A Central agora chega ao Lv. 37, com 393 × 393 × 11 blocos. Centrais no Lv. 33 podem expandir com seus depósitos e bordas existentes.

## 1.0.13

- A chance padrão por ciclo de geração natural no Sky Island passou de 25% para 50% durante o dia e de 35% para 70% à noite. Os limites locais passaram de 2 para 4 slimes e de 4 para 8 monstros noturnos.
- O valor de `naturalSlimes.probability` nos mundos existentes continua servindo de base. A chance diurna efetiva é o dobro desse valor, com teto de 100%.

## 1.0.12

- Compatibilidade com Superflat World No Slimes 3.2. O bloqueio de slimes desse mod deixa de atingir o bioma Sky Island e continua valendo em mundos superplanos comuns. Outros eventos Forge continuam sendo respeitados.
- A geração ambiental verifica se a entidade entrou no mundo antes de contabilizar o nascimento. Ative `diagnostics.ambientSpawns` na configuração do mundo para registrar os resultados de cada ciclo. O diagnóstico vem desativado.

## 1.0.11

- A preparação da expansão usa um orçamento separado da construção e verifica as posições afetadas em lotes por chunk, incluindo a borda antiga. A barra dura pelo menos 100 ticks e só libera a expansão quando as verificações terminam, em Criativo e Sobrevivência.
- A confirmação verifica novamente as condições da expansão e leva em conta alterações de blocos e entidades após a vistoria. Instale a 1.0.11 no cliente e no servidor ao jogar em multiplayer.

## 1.0.10

- A geração ambiental do bioma Sky Island procura posições perto do jogador em chunks ativos. Slimes podem nascer naturalmente na ilha inicial, inclusive nas proximidades do ponto de nascimento.
- O bioma reserva os nascimentos naturais de slimes para o dia. À noite, zumbis comuns, esqueletos comuns, aranhas comuns e creepers podem nascer em locais válidos pelas regras Vanilla, inclusive em áreas cobertas.

## 1.0.9

- A borda superficial de tijolos de pedra forma uma linha de um bloco, com conexões pelas faces e pelas quinas. A terra ocupa as posições internas das transições. As novas bordas usam o contorno corrigido na geração, na ativação e na expansão.

## 1.0.8

- A névoa subaquática do bioma Sky Island usa o verde suave `#3A4F34` para reduzir a saturação quando a visão do jogador se adapta ao mergulho. A água na superfície usa `#4D984F`.

## 1.0.7

- A superfície, a borda, as camadas e o território usam o mesmo círculo com tolerância de meio bloco. As extremidades ficam planas e simétricas com as dimensões anteriores. Ilhas existentes adotam o novo contorno na próxima expansão e obras autorizadas retomam o plano salvo.
- O bioma Sky Island usa água verde (`#4D984F`) e névoa subaquática verde (`#234F2A`).

## 1.0.6

- A superfície de terra começa com raio de 15 blocos. A borda de tijolos de pedra ocupa o anel externo de raio 16. As nove camadas de terra e a base acompanham a borda. No nível 33, a ilha tem 353 × 353 × 11 blocos.
- O território inclui a borda externa. A próxima expansão de uma ilha existente cresce a partir do seu limite salvo, preservando construções e escavações. Obras já autorizadas retomam o plano gravado.

## 1.0.5

- Ilha inicial com raio de 15 blocos. Cada evolução acrescenta 5 blocos de raio, em etapas simétricas. O limite é o nível 33, com raio de 175 blocos.
- Ativação e expansão custam 5 níveis de XP. A Central mantém o saldo excedente depositado anteriormente e usa os custos de materiais existentes.
- O modo Criativo pode ativar e expandir gratuitamente. A autorização confere o modo no servidor e aplica as regras de território e de obstáculos.
- Mundos anteriores conservam os níveis, os territórios e as construções existentes. Obras já autorizadas retomam o plano gravado e a próxima evolução usa as novas dimensões.

## 1.0.4

- Slimes diurnos podem nascer desde a ilha inicial. A geração natural usa a superfície exposta do bioma, aceita posições próximas ao ponto de nascimento do mundo e exige pelo menos 8 blocos de distância do jogador mais próximo por padrão.
- Expansões com obstáculos têm uma confirmação com contagens de blocos e entidades. A construção preserva as posições ocupadas, inclusive as que ficaram ocupadas após a autorização.
- A expansão confirmada retoma o plano salvo após reiniciar, mantém os custos fixos e continua sujeita aos limites de território.

## 1.0.3

- Bioma Sky Island exclusivo do Overworld de mundos novos do preset, com clima de Planícies, água verde-turquesa e névoa subaquática correspondente.
- Geração natural de monstros limitada a slimes diurnos, sobre terra ou grama com céu aberto e luz artificial zero. Chance inicial de 25% por tentativa elegível, grupos configuráveis de 1 a 2 e limite local de população.
- Animais de Planícies, lulas e salmões podem nascer em seus habitats. Geradores de criaturas, ovos, comandos e divisão de slimes seguem suas regras originais.
- Mundos anteriores mantêm o bioma e o gerador salvos.

## 1.0.2

- Custos fixos de terra e tijolos de pedra por nível, com saldo e reservas anteriores preservados.
- Modelos tridimensionais, estados independentes dos depósitos e barra de XP com os gráficos da HUD Vanilla.
- Expansões com 50 ticks entre etapas, respeitando os limites de construção e retomando conforme o progresso salvo.
- Texturas em pixel art de 64 × 64 para a Central e seu item.
- Central inicial em (0, 99, 0) em novos mundos Sky Island, com o spawn e as camadas inferiores ajustados.

## 1.0.1

- Coleta integral de XP em uma ação do servidor. Saldos parciais antigos completam o custo de uma só vez.
- Slots virtuais com capacidade baseada no custo real, ícones cinza durante o abastecimento, contador do que falta e indicação de material pronto.
- Abastecimento manual, por Shift e por funis conserva todos os itens excedentes. Estoques de mundos anteriores continuam disponíveis.
- A Central verifica os recursos, a área e o território antes de habilitar a ativação ou expansão.

## 1.0.0

- Central da Ilha com interface em português brasileiro e inglês americano, receita, automação de entrada e depósitos virtuais.
- Ativação e 65 expansões graduais com níveis de XP Vanilla, cálculo exato de materiais e recuperação de tijolos da borda.
- Registro de território por dimensão, fila persistente, desvinculação e revinculação.
- Preset Sky Island com ilha inicial, oceano contínuo e dimensões Vanilla para Nether e End.
- Gradle Wrapper, JUnit, GameTests e compilação pelo GitHub Actions.
