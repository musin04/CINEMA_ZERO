'use strict';
// Exhaustive finite-state model, not a proof of unmodeled Java/Android behavior.
// P=paused, R=playing, E=ended; pending 0=none, 1=current revision, 2=stale.
// One retained command ID, three queue positions, one guest. No wall clock or network.
function verifyCinemaModel(collect=false){
    const cases=[];
    const actions=["play","pause","seek","replay","capture-end","deliver-end","next","previous","auto-on","auto-off","grant","revoke","join","expire","guest-play","tag-play","tag-replay"];
    const initial={mode:"P",index:0,auto:true,pending:0,seen:false,guest:false,allowed:false};
    const key=s=>JSON.stringify(s);
    const step=(s,a,mutant="",metrics=null)=>{
        const n={...s};
        const change=()=>{if(metrics)metrics.revision++;if(n.pending===1)n.pending=2;};
        const play=()=>{if(n.mode==="P"||(mutant==="terminal"&&n.mode==="E")){n.mode="R";change();}};
        const replay=()=>{n.mode="R";change();};
        switch(a){
            case "play":play();break;
            case "pause":if(n.mode==="R"){n.mode="P";change();}break;
            case "seek":if(n.mode==="E")n.mode="P";change();break;
            case "replay":replay();break;
            case "capture-end":n.pending=1;break;
            case "deliver-end":
                if(n.mode!=="E"&&(n.pending===1||(mutant==="stale"&&n.pending===2))){
                    if(n.auto&&n.index<2){n.index++;n.mode="R";}
                    else if(n.auto&&mutant==="loop"){n.index=0;n.mode="R";}
                    else n.mode="E";
                    change();
                }break;
            case "next":if(n.index<2){n.index++;replay();}break;
            case "previous":if(n.index>0){n.index--;replay();}break;
            case "auto-on":case "auto-off":{
                const v=a==="auto-on";if(n.auto!==v){n.auto=v;change();}break;}
            case "grant":n.allowed=true;break;
            case "revoke":n.allowed=false;break;
            case "join":n.guest=true;break;
            case "expire":n.guest=false;break;
            case "guest-play":if((n.guest&&n.allowed)||mutant==="auth")play();break;
            case "tag-play":case "tag-replay":
                if(!n.seen||mutant==="retry"){n.seen=true;if(a==="tag-play")play();else replay();}break;
        }
        return n;
    };
    const properties=(s,a,n)=>{
        const same=key(s)===key(n);
        if(!["P","R","E"].includes(n.mode)||n.index<0||n.index>2)return "valid-state";
        if(a==="deliver-end"&&(s.pending!==1||s.mode==="E")&&!same)return "stale-end-is-inert";
        if(a==="deliver-end"&&s.pending===1&&s.mode!=="E"){
            if(s.auto&&s.index<2){
                if(n.index!==s.index+1||n.mode!=="R"||n.pending!==2)return "exactly-one-advance";
            }else if(n.index!==s.index||n.mode!=="E")return "terminal-never-loops";
        }
        if(a==="play"&&s.mode==="E"&&!same)return "terminal-needs-explicit-action";
        if(a==="guest-play"&&(!s.guest||!s.allowed)&&!same)return "guest-authorization";
        if(a.startsWith("tag-")&&s.seen&&!same)return "bounded-idempotency";
        if(a==="next"&&s.index===2&&!same||a==="previous"&&s.index===0&&!same)return "queue-boundaries";
        if(n.index!==s.index&&!["next","previous","deliver-end"].includes(a))return "source-change-requires-navigation";
        if(a==="revoke"&&n.allowed||a==="expire"&&n.guest)return "revocation";
        return null;
    };
    function explore(mutant=""){
        const queue=[{state:initial,trace:[]}],seen=new Set([key(initial)]);
        let edges=0,maxDepth=0;
        for(let cursor=0;cursor<queue.length;cursor++){
            const {state,trace}=queue[cursor];maxDepth=Math.max(maxDepth,trace.length);
            for(const a of actions){
                const n=step(state,a,mutant);edges++;
                if(collect&&!mutant)cases.push([...trace,a]);
                const failure=properties(state,a,n);
                if(failure)return {failure,trace:[...trace,a],states:seen.size,edges};
                const id=key(n);
                if(!seen.has(id)){seen.add(id);queue.push({state:n,trace:[...trace,a]});}
            }
        }
        return {states:seen.size,edges,maxDepth,closed:true};
    }
    const baseline=explore();
    if(!baseline.closed)throw new Error(JSON.stringify(baseline));
    const mutations={};
    for(const mutant of ["stale","loop","terminal","auth","retry"]){
        const result=explore(mutant);
        if(!result.failure)throw new Error("Undetected mutant "+mutant);
        mutations[mutant]=result;
    }
    const report={baseline,mutations,actions:actions.length};
    if(!collect)return report;
    const expected=cases.map(trace=>{
        let state=initial;
        return trace.map(action=>{
            const metrics={revision:0};
            const next=step(state,action,"",metrics);
            const sourceDelta=Number(next.index!==state.index);
            const queueDelta=Number(sourceDelta!==0||next.auto!==state.auto);
            const denied=Number(action==="guest-play"&&(!state.guest||!state.allowed));
            const projection=[next.mode,next.index,+next.auto,next.pending,+next.guest,+next.allowed,
                metrics.revision,sourceDelta,queueDelta,next.index+1,denied].join(",");
            state=next;
            return projection;
        });
    });
    return {report,cases,expected};
}
if(require.main===module)console.log(JSON.stringify(verifyCinemaModel(),null,2));
module.exports={verifyCinemaModel};
