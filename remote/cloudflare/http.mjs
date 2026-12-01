import {Buffer} from 'node:buffer';

// Keep the streaming body limit and the commit-before-reply contract on both runtimes.
export async function brokerResponse(broker,request,address){
  const req={method:request.method,url:request.url,headers:Object.fromEntries(request.headers),
    socket:{remoteAddress:address},
    async *[Symbol.asyncIterator](){
      if(!request.body)return;
      const reader=request.body.getReader();
      try{
        for(;;){const {done,value}=await reader.read();if(done)return;yield Buffer.from(value);}
      }finally{await reader.cancel().catch(()=>{});reader.releaseLock();}
    }};
  let response,finish,headers;
  const res={
    once(event,callback){if(event==='finish')finish=callback;},
    writeHead(status,values){this.statusCode=status;headers=values;this.headersSent=true;},
    end(value){response=new Response(value,{status:this.statusCode,headers});this.writableEnded=true;finish?.();},
    destroy(){throw Error('Response interrupted');}
  };
  await broker.handle(req,res);
  if(new URL(request.url).protocol==='https:')response.headers.set('Strict-Transport-Security','max-age=31536000');
  return response;
}
