package es.cinemazero.core;

import java.util.HashSet;
import java.util.List;

/** Certificate identity only. Android still verifies the actual APK and its signed lineage. */
public final class UpdateTrustPolicy {
    private UpdateTrustPolicy(){}
    /** Reject coercion by JSON clients; mirror the stable broker's strict metadata types. */
    public static boolean validMetadata(Object packageName,Object code,Object name,Object size,Object digest,String expectedPackage){
        if(expectedPackage==null||!expectedPackage.equals(packageName)||!(name instanceof String)||
            !((String)name).matches("[0-9]+\\.[0-9]+\\.[0-9]+")||
            !(digest instanceof String)||!((String)digest).matches("[0-9a-f]{64}"))return false;
        return boundedInteger(code,2100000000L)&&boundedInteger(size,200L*1024*1024);
    }
    private static boolean boundedInteger(Object raw,long max){
        if(!(raw instanceof Integer)&&!(raw instanceof Long))return false;
        long value=((Number)raw).longValue();
        return value>=1&&value<=max;
    }
    private static boolean valid(List<?> certificates){
        if(certificates==null||certificates.isEmpty())return false;
        for(Object certificate:certificates)if(certificate==null)return false;
        return new HashSet<>(certificates).size()==certificates.size();
    }
    public static <T> boolean compatible(List<T> current,List<T> candidate,
            boolean rotationAllowed,List<T> before,List<T> after){
        if(!valid(current)||!valid(candidate))return false;
        if(new HashSet<>(current).equals(new HashSet<>(candidate)))return true;
        if(!rotationAllowed||current.size()!=1||candidate.size()!=1||!valid(before)||!valid(after)
            ||after.size()<=before.size())return false;
        if(!current.get(0).equals(before.get(before.size()-1))
            ||!candidate.get(0).equals(after.get(after.size()-1)))return false;
        for(int i=0;i<before.size();i++)if(!before.get(i).equals(after.get(i)))return false;
        return true;
    }
}
