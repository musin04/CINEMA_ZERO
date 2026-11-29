import es.cinemazero.core.ConnectionRecovery;

public final class ConnectionRecoveryTest {
    private static void check(boolean okay,String message){if(!okay)throw new AssertionError(message);}
    public static void main(String[] args){
        check(ConnectionRecovery.delayMs(0)==0,"initial");
        check(ConnectionRecovery.delayMs(1)==1000,"first retry");
        check(ConnectionRecovery.delayMs(2)==2000,"backoff 2");
        check(ConnectionRecovery.delayMs(3)==4000,"backoff 3");
        check(ConnectionRecovery.delayMs(4)==8000,"backoff 4");
        check(ConnectionRecovery.delayMs(5)==12000,"capped");
        check(ConnectionRecovery.delayMs(999)==12000,"overlarge count");
        String token="abcdef0123456789abcdef0123456789abcdef01";
        check(ConnectionRecovery.canSwitchHost("192.168.1.10","192.168.1.11",token,token),"private same room");
        check(!ConnectionRecovery.canSwitchHost("192.168.1.10","8.8.8.8",token,token),"public IP blocked");
        check(!ConnectionRecovery.canSwitchHost("192.168.1.10","192.168.1.11",token,"0123456789abcdef0123456789abcdef01234567"),"different room blocked");
        check(!ConnectionRecovery.canSwitchHost("192.168.1.10","192.168.1.10",token,token),"unchanged IP");
        check(!ConnectionRecovery.canSwitchHost("192.168.1.10","evil.example",token,token),"DNS blocked");
        check(ConnectionRecovery.remoteRoomMissing(404)&&ConnectionRecovery.remoteRoomMissing(410),"lost room");
        check(!ConnectionRecovery.remoteRoomMissing(403)&&!ConnectionRecovery.remoteRoomMissing(503),"do not rotate on temporary/auth failure");
        check(ConnectionRecovery.retryRemoteCreation(503,2)&&ConnectionRecovery.retryRemoteCreation(0,1),"temporary creation failures retry");
        check(!ConnectionRecovery.retryRemoteCreation(403,1)&&!ConnectionRecovery.retryRemoteCreation(503,3),"bounded retries and authorization");
        check(ConnectionRecovery.remoteDelayMs(429,1)==60000,"honor rate limit");
        System.out.println("ConnectionRecoveryTest PASS");
    }
}
