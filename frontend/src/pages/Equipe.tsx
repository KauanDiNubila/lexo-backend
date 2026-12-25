import { useEffect, useState, type FormEvent } from "react";
import { api } from "../lib/api";
import { useAuth } from "../lib/auth";
import { Card } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";

type Usuario = { id: string; name: string; email: string; role: string; totpEnabled: boolean };
type Convite = { id: string; name: string; email: string; role: string };

const PAPEIS = ["ADMIN", "ADVOGADO", "SECRETARIA"];
const NOMES_NO_AVISO = 5;

export function Equipe() {
  const { usuario: eu } = useAuth();
  const [usuarios, setUsuarios] = useState<Usuario[]>([]);
  const [convites, setConvites] = useState<Convite[]>([]);
  const [carregando, setCarregando] = useState(true);
  const [erro, setErro] = useState<string | null>(null);

  const [aberto, setAberto] = useState(false);
  const [nome, setNome] = useState("");
  const [email, setEmail] = useState("");
  const [papel, setPapel] = useState("ADVOGADO");
  const [salvando, setSalvando] = useState(false);
  const [erroForm, setErroForm] = useState<string | null>(null);

  async function carregar(mostrarCarregando = true) {
    if (mostrarCarregando) setCarregando(true);
    setErro(null);
    try {
      const [us, cs] = await Promise.all([
        api.get<Usuario[]>("/api/usuarios"),
        api.get<Convite[]>("/api/usuarios/convites"),
      ]);
      setUsuarios(us);
      setConvites(cs);
    } catch (e) {
      setErro((e as Error).message);
    } finally {
      setCarregando(false);
    }
  }

  useEffect(() => {
    carregar();
  }, []);

  async function convidar(e: FormEvent) {
    e.preventDefault();
    setErroForm(null);
    setSalvando(true);
    try {
      await api.post("/api/usuarios/convites", { name: nome, email, role: papel });
      setNome("");
      setEmail("");
      setPapel("ADVOGADO");
      setAberto(false);
      await carregar(false);
    } catch (e) {
      setErroForm((e as Error).message);
    } finally {
      setSalvando(false);
    }
  }

  async function mudarPapel(u: Usuario, role: string) {
    try {
      await api.patch("/api/usuarios/papel", { userId: u.id, role });
      await carregar(false);
    } catch (e) {
      alert((e as Error).message);
      return;
    }
    if (role === "SECRETARIA") await oferecerRevogarPortais(u);
  }

  async function remover(u: Usuario) {
    if (!confirm("Remover este usuário?")) return;
    await api.del(`/api/usuarios/${u.id}`);
    await carregar(false);
    await oferecerRevogarPortais(u);
  }

  async function oferecerRevogarPortais(u: Usuario) {
    const rota = `/api/clientes/portais?criadoPor=${u.id}`;
    try {
      const portais = await api.get<{ id: string; name: string }[]>(rota);
      if (portais.length === 0) return;
      const nomes = portais.slice(0, NOMES_NO_AVISO).map((p) => p.name).join(", ");
      const restantes = portais.length - NOMES_NO_AVISO;
      const revogar = confirm(
        `${u.name} criou ${portais.length} link(s) de portal que continuam ativos e mostram os honorários: ` +
          `${nomes}${restantes > 0 ? ` e mais ${restantes}` : ""}.\n\n` +
          "Revogar agora? Os clientes que usam esses links também perdem o acesso, até receberem um link novo."
      );
      if (revogar) await api.del(rota);
    } catch {
      alert(`Não foi possível verificar ou revogar os links de portal criados por ${u.name}. Confira na tela de clientes.`);
    }
  }

  async function revogar(id: string) {
    await api.del(`/api/usuarios/convites/${id}`);
    await carregar(false);
  }

  return (
    <div>
      <div className="mb-5.5 flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">Equipe</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            {usuarios.length} usuário(s)
          </p>
        </div>
        <Button size="lg" onClick={() => setAberto(true)}>
          + Convidar
        </Button>
      </div>

      {erro && <div className="mb-4 text-sm text-destructive">{erro}</div>}

      <Card className="mb-5.5 gap-0 overflow-hidden py-0">
        {carregando ? (
          <div className="p-10 text-center text-sm text-muted-foreground">Carregando...</div>
        ) : (
          <table className="w-full border-collapse">
            <thead>
              <tr className="text-left text-xs text-muted-foreground">
                <th className="px-5 py-3.5 font-semibold">NOME</th>
                <th className="px-5 py-3.5 font-semibold">EMAIL</th>
                <th className="px-5 py-3.5 font-semibold">PAPEL</th>
                <th className="px-5 py-3.5 font-semibold">2FA</th>
                <th className="px-5 py-3.5" />
              </tr>
            </thead>
            <tbody>
              {usuarios.map((u) => (
                <tr key={u.id} className="border-t border-border text-sm">
                  <td className="px-5 py-3.5 font-semibold">
                    {u.name} {u.id === eu?.id && <span className="text-xs text-primary">(você)</span>}
                  </td>
                  <td className="px-5 py-3.5 text-muted-foreground">{u.email}</td>
                  <td className="px-5 py-3.5">
                    {u.id === eu?.id ? (
                      <span className="text-muted-foreground">{u.role}</span>
                    ) : (
                      <Select value={u.role} onValueChange={(value) => mudarPapel(u, value)}>
                        <SelectTrigger size="sm" className="w-36">
                          <SelectValue />
                        </SelectTrigger>
                        <SelectContent>
                          {PAPEIS.map((p) => (
                            <SelectItem key={p} value={p}>{p}</SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                    )}
                  </td>
                  <td className="px-5 py-3.5">
                    {u.totpEnabled ? (
                      <span className="text-foreground">●</span>
                    ) : (
                      <span className="text-muted-foreground">○</span>
                    )}
                  </td>
                  <td className="px-5 py-3.5 text-right">
                    {u.id !== eu?.id && (
                      <button onClick={() => remover(u)} className="text-[13px] font-medium text-destructive hover:underline">
                        Remover
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Card>

      {convites.length > 0 && (
        <>
          <h2 className="mb-2.5 text-[15px] font-semibold text-muted-foreground">Convites pendentes</h2>
          <Card className="gap-0 overflow-hidden py-0">
            <table className="w-full border-collapse">
              <tbody>
                {convites.map((c) => (
                  <tr key={c.id} className="border-t border-border text-sm first:border-t-0">
                    <td className="px-5 py-3 font-semibold">{c.name}</td>
                    <td className="px-5 py-3 text-muted-foreground">{c.email}</td>
                    <td className="px-5 py-3 text-muted-foreground">{c.role}</td>
                    <td className="px-5 py-3 text-right">
                      <button onClick={() => revogar(c.id)} className="text-[13px] font-medium text-destructive hover:underline">
                        Revogar
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </Card>
        </>
      )}

      <Dialog open={aberto} onOpenChange={setAberto}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Convidar para a equipe</DialogTitle>
          </DialogHeader>
          <form onSubmit={convidar} className="flex flex-col gap-3.5">
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="nome">Nome *</Label>
              <Input id="nome" value={nome} onChange={(e) => setNome(e.target.value)} required />
            </div>
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="email">Email *</Label>
              <Input id="email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} required />
            </div>
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="papel">Papel</Label>
              <Select value={papel} onValueChange={setPapel}>
                <SelectTrigger id="papel">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {PAPEIS.map((p) => (
                    <SelectItem key={p} value={p}>{p}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            {erroForm && <div className="text-[13px] text-destructive">{erroForm}</div>}
            <DialogFooter>
              <Button type="button" variant="ghost" size="lg" onClick={() => setAberto(false)}>
                Cancelar
              </Button>
              <Button type="submit" size="lg" disabled={salvando}>
                {salvando ? "Enviando..." : "Enviar convite"}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>
    </div>
  );
}
