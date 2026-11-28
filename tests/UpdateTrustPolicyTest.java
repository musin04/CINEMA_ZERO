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
        String digest="a".repeat(64),pkg="es.cinemazero";
        check(UpdateTrustPolicy.validMetadata(pkg,47,"3.2.13",1024L,digest,pkg),"valid strict metadata");
        check(UpdateTrustPolicy.validMetadata(pkg,2100000000L,"3.2.13",209715200L,digest,pkg),"inclusive limits");
        for(Object bad:new Object[]{null,"47",47.0,47.5,0,-1,2100000001L})
            check(!UpdateTrustPolicy.validMetadata(pkg,bad,"3.2.13",1024,digest,pkg),"invalid version code "+bad);
        for(Object bad:new Object[]{null,"1024",1024.0,0,-1,209715201L})
            check(!UpdateTrustPolicy.validMetadata(pkg,47,"3.2.13",bad,digest,pkg),"invalid size "+bad);
        for(Object bad:new Object[]{null,42,"3.2","3.2.13.4","beta"})
            check(!UpdateTrustPolicy.validMetadata(pkg,47,bad,1024,digest,pkg),"invalid version name");
        check(!UpdateTrustPolicy.validMetadata("other",47,"3.2.13",1024,digest,pkg),"wrong package");
        check(!UpdateTrustPolicy.validMetadata(pkg,47,"3.2.13",1024,"A".repeat(64),pkg),"noncanonical digest");
        System.out.println("PASS update signer identity and strict forward lineage policy (not APK signature verification)");
    }
}
