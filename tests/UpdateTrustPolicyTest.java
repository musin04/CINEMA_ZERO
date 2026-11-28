import es.cinemazero.core.UpdateTrustPolicy;
import java.util.Arrays;
import java.util.List;

public final class UpdateTrustPolicyTest {
    private static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
    public static void main(String[] args){
        List<String> a=List.of("cert-A"),b=List.of("cert-B"),c=List.of("cert-C");
        List<String> ab=List.of("cert-A","cert-B"),abc=List.of("cert-A","cert-B","cert-C");
        check(UpdateTrustPolicy.compatible(a,a,false,null,null),"legacy exact signer");
        check(UpdateTrustPolicy.compatible(ab,List.of("cert-B","cert-A"),false,null,null),"same multi signer set");
        check(!UpdateTrustPolicy.compatible(null,b,true,a,ab),"missing signer");
        check(!UpdateTrustPolicy.compatible(Arrays.asList("cert-A",null),a,false,null,null),"null signer");
        check(!UpdateTrustPolicy.compatible(List.of("cert-A","cert-A"),a,false,null,null),"duplicate signer");
        check(!UpdateTrustPolicy.compatible(a,b,false,a,ab),"pre-28 rotation denied");
        check(UpdateTrustPolicy.compatible(a,b,true,a,ab),"forward rotation");
        check(UpdateTrustPolicy.compatible(b,c,true,ab,abc),"forward extension");
        check(!UpdateTrustPolicy.compatible(b,a,true,ab,a),"rollback denied");
        check(!UpdateTrustPolicy.compatible(a,c,true,a,List.of("cert-B","cert-C")),"unrelated lineage");
        check(!UpdateTrustPolicy.compatible(a,b,true,a,abc),"wrong active certificate");
        check(!UpdateTrustPolicy.compatible(a,b,true,null,ab),"missing lineage");
        check(!UpdateTrustPolicy.compatible(ab,b,true,ab,abc),"multi signer rotation denied");
        check(!UpdateTrustPolicy.compatible(a,b,true,a,List.of("cert-A","cert-B","cert-B")),"duplicate lineage");
        System.out.println("PASS update signer identity and strict forward lineage policy (not APK signature verification)");
    }
}
