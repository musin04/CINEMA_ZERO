import es.cinemazero.core.CastTickets;

/** Entropy, source binding, expiration and explicit revocation unit tests. */
public final class CastTicketsTest {
    static int assertions;
    static void ok(boolean b,String msg){assertions++;if(!b)throw new AssertionError(msg);}
    static void rejects(Runnable block,String msg){
        boolean failed=false;try{block.run();}catch(IllegalArgumentException e){failed=true;}
        ok(failed,msg);
    }
    public static void main(String[] args){
        CastTickets issuer=new CastTickets();
        long now=1_000_000_000L;
        CastTickets.Ticket first=issuer.issue(1,1,now);
        ok(first.bearer.matches("[A-Za-z0-9_-]{43}"),"strong unpredictable random ticket");
        ok(first.expiresAt==now+CastTickets.TTL_MS,"ticket has bounded lifetime");
        ok(first.path("abcdef").matches("/cast/abcdef\\?ticket=[A-Za-z0-9_-]{43}&source=1"),
            "Cast URI includes separate room and source");
        ok(issuer.valid(first.bearer,1,1,now),"valid source ticket accepted");
        ok(issuer.valid(first.bearer,1,1,first.expiresAt-1),"still valid until expiry");
        ok(!issuer.valid(first.bearer,1,1,first.expiresAt),"expired ticket rejected");
        ok(!issuer.valid(first.bearer,1,1,-1),"invalid clock rejected");
        String alphabet="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        int last=alphabet.indexOf(first.bearer.charAt(42));
        String noncanonical=first.bearer.substring(0,42)+alphabet.charAt(last+1);
        ok(!issuer.valid(noncanonical,1,1,now),"noncanonical alias with identical decoded bytes rejected");
        ok(!issuer.valid(first.bearer,2,1,now),"ticket cannot be used for next item");
        ok(!issuer.valid(first.bearer,1,2,now),"ticket cannot be used after source switch");
        ok(!issuer.valid(first.bearer.substring(1),1,1,now),"truncated bearer rejected");
        ok(!issuer.valid(first.bearer.substring(0,42)+"A",1,1,now)||
            first.bearer.endsWith("A"),"tampered bearer rejected");
        CastTickets.Ticket second=issuer.issue(2,5,now+1);
        ok(!issuer.valid(first.bearer,1,1,now+1),"rotating token revokes previous");
        ok(issuer.valid(second.bearer,2,5,now+1),"next ticket works");
        issuer.revoke();
        ok(!issuer.valid(second.bearer,2,5,now+2),"owner revocation works");
        rejects(()->issuer.issue(0,1,now),"invalid source never creates token");
        issuer.close();
        rejects(()->issuer.issue(3,1,now),"closed server cannot create token");
        System.out.println("PASS CastTicketsTest: "+assertions+" assertions");
    }
}