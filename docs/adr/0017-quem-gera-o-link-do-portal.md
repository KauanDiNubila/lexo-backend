# ADR 0017: Quem gera o link do portal

- Status: Proposto
- Data: 2026-12-25

## Contexto

O link do portal mostra ao cliente os processos e os honorários dele. A SECRETARIA recebe 403 no financeiro, mas podia gerar o link e ver os honorários por ele. O sistema também não guardava quem gerou cada link, e um link continuava valendo por até 90 dias depois que o autor saía do escritório.

## Decisão

**Só ADVOGADO e ADMIN geram o link.** Quem gera recebe o token e enxerga os honorários, então a permissão é a mesma do financeiro. Revogar continua liberado para todos os papéis, porque só retira acesso.

**O link guarda quem o gerou.** O cliente registra o id e o nome do autor, e a tela de clientes mostra o nome. Gerar e revogar publicam `GEROU_LINK_PORTAL` e `REVOGOU_LINK_PORTAL` na auditoria.

**Remover ou rebaixar uma pessoa não revoga os links dela sozinho.** Os clientes usam esses links, e uma revogação automática cortaria o acesso deles. Depois de remover alguém ou mudar o papel para SECRETARIA, a tela mostra os links ativos da pessoa (`GET /api/clientes/portais?criadoPor=`) e pergunta se deve revogar. Um único `DELETE` na mesma rota revoga todos ou nenhum, com um registro de auditoria por cliente.

**Toda mudança em um cliente trava a linha antes de ler.** Assim, uma edição em andamento não regrava um link que acabou de ser revogado. Uma regra no `ArchitectureTest` impede que serviços que gravam clientes usem `LoadClientPort`.

## Consequências

- Links gerados antes desta mudança não têm autor e não aparecem na lista da remoção.
- Se o administrador recusar a revogação, a pessoa removida ou rebaixada continua vendo o portal desses clientes, com os honorários, até o link expirar.
- O nome do autor é o do momento da geração. O id é o que identifica a pessoa.

## Referências

- ADR 0006, corte de sessão para tokens de acesso.
