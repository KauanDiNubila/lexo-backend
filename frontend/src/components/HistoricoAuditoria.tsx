import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

type Registro = {
  id: string;
  userId: string | null;
  userName: string;
  action: string;
  entityType: string | null;
  entityId: string | null;
  description: string;
  createdAt: string;
};

const POR_PAGINA = 200;

function fimDoDia(dia: string) {
  return new Date(`${dia}T23:59:59.999`).toISOString();
}

export function HistoricoAuditoria() {
  const [registros, setRegistros] = useState<Registro[]>([]);
  const [emails, setEmails] = useState<Map<string, string> | null>(null);
  const [ate, setAte] = useState("");
  const [temMais, setTemMais] = useState(false);
  const [carregando, setCarregando] = useState(true);
  const [erro, setErro] = useState<string | null>(null);
  const pedidoAtual = useRef(0);

  async function carregar(filtro: string, anteriores: Registro[]) {
    const pedido = ++pedidoAtual.current;
    setCarregando(true);
    setErro(null);
    try {
      const pagina = await api.get<Registro[]>(`/api/auditoria${filtro}`);
      if (pedido !== pedidoAtual.current) return;
      setRegistros([...anteriores, ...pagina]);
      setTemMais(pagina.length === POR_PAGINA);
    } catch (e) {
      if (pedido === pedidoAtual.current) setErro((e as Error).message);
    } finally {
      if (pedido === pedidoAtual.current) setCarregando(false);
    }
  }

  useEffect(() => {
    carregar(ate ? `?ate=${encodeURIComponent(fimDoDia(ate))}` : "", []);
  }, [ate]);

  useEffect(() => {
    api
      .get<{ id: string; email: string }[]>("/api/usuarios")
      .then((equipe) => setEmails(new Map(equipe.map((u) => [u.id, u.email]))))
      .catch(() => setEmails(null));
  }, []);

  function carregarAnteriores() {
    const ultimo = registros[registros.length - 1];
    carregar(`?ate=${encodeURIComponent(ultimo.createdAt)}&antesDe=${ultimo.id}`, registros);
  }

  function identificacao(r: Registro) {
    if (!r.userId) return null;
    return emails?.get(r.userId) ?? `${emails ? "fora da equipe · " : ""}id ${r.userId}`;
  }

  return (
    <div style={{ marginTop: 8 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Auditoria</h2>
      <p style={{ color: "var(--color-text-muted)", fontSize: 14, margin: "0 0 16px" }}>
        {registros.length} evento(s) carregado(s) · consumidos do Kafka pelo <code>auditoria-service</code>
      </p>
      <div className="mb-3.5 flex items-center gap-2">
        <Label htmlFor="auditoria-ate">Até o dia</Label>
        <Input id="auditoria-ate" type="date" className="w-44" value={ate} onChange={(e) => setAte(e.target.value)} />
        {ate && (
          <Button variant="outline" size="sm" onClick={() => setAte("")}>
            Ver os mais recentes
          </Button>
        )}
      </div>
      {erro && <div className="mb-3.5 text-sm text-destructive">{erro}</div>}
      <div className="card" style={{ overflow: "hidden" }}>
        {registros.length === 0 ? (
          <div style={{ padding: 40, textAlign: "center", color: "var(--color-text-muted)" }}>
            {carregando ? "Carregando..." : ate ? "Nenhum evento até esse dia." : "Nenhum evento ainda. Crie um cliente ou processo para gerar eventos."}
          </div>
        ) : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead>
              <tr style={{ textAlign: "left", color: "var(--color-text-muted)", fontSize: 12 }}>
                <th style={{ padding: "0.85rem 1.25rem", fontWeight: 600 }}>AÇÃO</th>
                <th style={{ padding: "0.85rem 1.25rem", fontWeight: 600 }}>DESCRIÇÃO</th>
                <th style={{ padding: "0.85rem 1.25rem", fontWeight: 600 }}>POR</th>
                <th style={{ padding: "0.85rem 1.25rem", fontWeight: 600 }}>QUANDO</th>
              </tr>
            </thead>
            <tbody>
              {registros.map((r) => (
                <tr key={r.id} style={{ borderTop: "1px solid var(--color-border)", fontSize: 14 }}>
                  <td style={{ padding: "0.85rem 1.25rem" }}>
                    <span style={{ fontSize: 12, fontWeight: 700, color: "var(--color-primary)", background: "var(--color-primary-soft)", padding: "0.2rem 0.6rem", borderRadius: 6 }}>
                      {r.action}
                    </span>
                  </td>
                  <td style={{ padding: "0.85rem 1.25rem" }}>
                    {r.description}
                    {r.entityType === "USUARIO" && r.entityId && (
                      <div style={{ fontSize: 12, color: "var(--color-text-muted)" }}>id {r.entityId}</div>
                    )}
                  </td>
                  <td style={{ padding: "0.85rem 1.25rem", color: "var(--color-text-muted)" }}>
                    {r.userName}
                    <div style={{ fontSize: 12 }}>{identificacao(r)}</div>
                  </td>
                  <td style={{ padding: "0.85rem 1.25rem", color: "var(--color-text-muted)" }}>
                    {new Date(r.createdAt).toLocaleString("pt-BR")}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
      {temMais && (
        <div className="mt-3.5 text-center">
          <Button
            variant="outline"
            size="sm"
            disabled={carregando}
            onClick={carregarAnteriores}
          >
            {carregando ? "Carregando..." : "Carregar eventos anteriores"}
          </Button>
        </div>
      )}
    </div>
  );
}
