package fr.eri.eripulse.core;

/** Side-scoped generations for network observations, including codec calls spanning capture boundaries. */
public final class PacketCaptureRouter {
    public enum Side { CLIENT, SERVER }
    public record Run(long token, Side side, PacketLedger ledger) {}
    private static volatile Run client, server;
    private static long nextToken;
    private PacketCaptureRouter() {}
    private static Run current(Side side) { return side==Side.CLIENT?client:server; }
    public static synchronized Run begin(Side side,long originNs) {
        if(side==null||current(side)!=null)return null;
        if(nextToken==Long.MAX_VALUE)return null;
        Run run=new Run(++nextToken,side,new PacketLedger(originNs));
        if(side==Side.CLIENT)client=run;else server=run;
        return run;
    }
    public static long token(Side side) { Run r=current(side);return r==null?0:r.token(); }
    public static void observe(Side side,long token,PacketLedger.Stream stream,Class<?> type,int bytes,long now) {
        if(token==0)return;
        Run r=current(side);if(r!=null&&r.token()==token)r.ledger().observe(stream,type,bytes,now);
    }
    public static synchronized void detach(Run run) {
        if(run==null)return;
        if(current(run.side())==run) { if(run.side()==Side.CLIENT)client=null;else server=null; }
        run.ledger().seal();
    }
    public static PacketLedger.Snapshot end(Run run) {
        if(run==null)return null;detach(run);return run.ledger().closeAndSnapshot();
    }
}
