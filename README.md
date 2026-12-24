# Projeto-SD — Orquestração de Tarefas

Projeto desenvolvido no âmbito da unidade curricular de Sistemas Distribuídos (Universidade do Minho, 2026/2027), conforme o enunciado em [`main.pdf`](main.pdf).

## Estrutura do Projeto

```text
Projeto-SD/
├── src/
│   ├── protocol/     # Fase 1: Protocolo binário, tipos de mensagem, framing/tags e serialização (DataInputStream/DataOutputStream)
│   ├── client/       # Fase 1: Biblioteca cliente (independente da UI), desmultiplexador e suporte multi-threaded
│   ├── server/       # Fases 2–3: Servidor de coordenação, auth/tokens, orquestração de DAGs e gestão de agentes
│   ├── ui/           # Interface com o utilizador (cliente e administrador) sobre a biblioteca cliente
│   └── tests/        # Fase 4: Testes de carga, escalabilidade e robustez (ex.: clientes lentos)
├── Makefile          # Compilação e execução usando apenas javac/java (sem dependências externas)
├── agent.jar         # Programa genérico de agente fornecido
├── AgentClient.java  # Cliente de exemplo para testar RPCs diretos a um agente
└── main.pdf          # Enunciado do trabalho prático
```

## Fases de Desenvolvimento

1. **Protocolo e cliente** *(concluída)* — Protocolo binário (`Data[Input|Output]Stream`), modelos/DTOs de estado e agentes, validação estrutural de DAGs, conexão única TCP com framing/tags, desmultiplexador e biblioteca cliente concorrente com todas as 10 operações e testes da Fase 1.
2. **Servidor, autenticação e tokens** *(próxima)* — Registo/login (utilizador e admin), limites de tokens ($T$, $L_C$, $L_I$), janelas de utilização, notificações de bloqueio/retoma e proteção contra clientes lentos.
3. **Grafos e agentes** — Execução de DAGs, pool de $N$ conexões reutilizáveis por agente, registo/remoção segura de agentes e otimização de comunicação local (funcionalidade avançada).
4. **Testes e desempenho** — Cenários de carga, escalabilidade, robustez (cliente que não lê respostas) e análise para o relatório.

## Restrições Técnicas (Enunciado)

- Apenas **uma única conexão TCP** por cliente com o servidor.
- Protocolo binário próprio usando apenas `DataInputStream` / `DataOutputStream`.
- Apenas APIs Java padrão usadas nos guiões práticos da UC (sem pacotes ou bibliotecas externas).
- Nenhuma thread do servidor pode escrever em mais do que um socket (escrita dedicada por socket para tolerar clientes lentos).

## Comandos Úteis

```bash
make help
make compile
make test-phase1
make clean
make run-agent AGENT_TYPE=A AGENT_PORT=9001 AGENT_MAX=2
make run-agent-client AGENT_HOST=localhost AGENT_PORT=9001
```
