SRC_DIR := src
BIN_DIR := bin
JAVAC := javac
JAVA := java

# Parâmetros de exemplo para testar um agente fornecido
AGENT_TYPE ?= A
AGENT_PORT ?= 9001
AGENT_MAX ?= 2
AGENT_HOST ?= localhost

.PHONY: all compile clean test-phase1 run-agent run-agent-client help

all: compile

compile:
	@SOURCES=$$(find $(SRC_DIR) -name '*.java'); \
	if [ -z "$$SOURCES" ]; then \
		echo "Nenhum ficheiro .java encontrado em $(SRC_DIR)/."; \
	else \
		mkdir -p $(BIN_DIR); \
		$(JAVAC) -sourcepath $(SRC_DIR) -d $(BIN_DIR) $$SOURCES; \
		echo "Compilação concluída em $(BIN_DIR)/."; \
	fi

clean:
	@rm -rf $(BIN_DIR)
	@echo "Diretório $(BIN_DIR)/ removido."

test-phase1: compile
	$(JAVA) -cp $(BIN_DIR) tests.Phase1Test

run-agent:
	$(JAVA) -jar agent.jar $(AGENT_TYPE) $(AGENT_PORT) $(AGENT_MAX)

run-agent-client:
	$(JAVA) AgentClient.java $(AGENT_HOST) $(AGENT_PORT)

help:
	@echo "Alvos disponíveis:"
	@echo "  make compile           Compila todos os ficheiros .java em src/ para bin/"
	@echo "  make clean             Remove os ficheiros compilados (bin/)"
	@echo "  make test-phase1       Executa os testes da Fase 1 (protocolo e biblioteca cliente)"
	@echo "  make run-agent         Lança um agente (AGENT_TYPE=A AGENT_PORT=9001 AGENT_MAX=2)"
	@echo "  make run-agent-client  Lança o cliente de teste do agente (AGENT_HOST=localhost AGENT_PORT=9001)"
