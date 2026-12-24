import { translate as translateUi } from '../../i18n';
import {Component, ElementRef, Input, OnDestroy, signal, ViewChild, ChangeDetectionStrategy} from '@angular/core';
import {Avatar} from '../../shared/avatar';

// Inspect dimensions before decoding. The server independently validates the final JPEG.
export function inspectPhoto(buffer:ArrayBuffer):boolean{
  const v=new DataView(buffer);
  const byte=(n:number)=>v.getUint8(n);
  const text=(at:number,len:number)=>String.fromCharCode(...new Uint8Array(buffer,at,len));
  const valid=(w:number,h:number)=>w>0 && h>0 && Math.max(w,h)<=8192 && w*h<=20000000;
  try{
    if(v.getUint32(0)===0x89504e47 && v.getUint32(4)===0x0d0a1a0a && text(12,4)==='IHDR')
      return valid(v.getUint32(16),v.getUint32(20));
    if(text(0,4)==='RIFF' && text(8,4)==='WEBP'){
      const kind=text(12,4);
      if(kind==='VP8X')return !(byte(20)&2) && valid(1+(v.getUint32(24,true)&0xffffff),1+v.getUint16(27,true)+byte(29)*65536);
      if(kind==='VP8L')return valid(1+(v.getUint16(21,true)&16383),1+((v.getUint32(21,true)>>>14)&16383));
      if(kind==='VP8 ')return valid(v.getUint16(26,true)&16383,v.getUint16(28,true)&16383);
    }
    if(v.getUint16(0)===0xffd8){
      let at=2;
      while(at<buffer.byteLength && byte(at)===255){
        while(byte(at)===255)at++;
        const marker=byte(at++),size=v.getUint16(at);
        if(size<2 || marker===0xda || marker===0xd9)return false;
        if([0xc0,0xc1,0xc2].includes(marker))return valid(v.getUint16(at+5),v.getUint16(at+3));
        at+=size;
      }
    }
  }catch{return false;}
  return false;
}

@Component({
  selector:'app-avatar-editor',standalone:true,imports:[Avatar],
  templateUrl:'./avatar-editor.html',changeDetection: ChangeDetectionStrategy.Eager,
styleUrl:'./avatar-editor.css'
})
export class AvatarEditor implements OnDestroy {
  readonly tr = translateUi;

  @Input() original='';
  @Input() name='';
  @Input() disabled=false;
  @ViewChild('canvas',{static:true}) canvas!:ElementRef<HTMLCanvasElement>;
  busy=signal(false);
  problem=signal('');
  editing=signal(false);
  removed=false;
  zoom=1; x=50; y=50;
  private generation=0;
  private source?:ImageBitmap;

  async choose(input:HTMLInputElement){
    const file=input.files?.[0];
    input.value='';
    if(!file || this.disabled)return;
    const generation=++this.generation;
    this.busy.set(true);this.problem.set('');
    try{
      if(file.size>5*1024*1024)throw new Error('Escolha uma foto de até 5 MB.');
      if(!inspectPhoto(await file.arrayBuffer()))throw new Error('Use uma imagem JPG, PNG ou WebP estática de até 20 megapixels e 8192 px por lado.');
      const bitmap=await createImageBitmap(file,{imageOrientation:'from-image'});
      if(this.generation!==generation){bitmap.close();return;}
      this.source?.close();
      this.source=bitmap;this.removed=false;
      this.editing.set(true);
      this.center();
    }catch(e){
      if(this.generation===generation)this.problem.set(e instanceof Error && !(e instanceof DOMException)?e.message:'Não foi possível abrir a imagem. Escolha outra foto.');
    }finally{
      if(this.generation===generation)this.busy.set(false);
    }
  }

  center(){this.zoom=1;this.x=this.y=50;this.draw();}
  draw(){
    const source=this.source;
    if(!source)return;
    const ctx=this.canvas.nativeElement.getContext('2d')!;
    const size=Math.min(source.width,source.height)/this.zoom;
    ctx.fillStyle='#111920';ctx.fillRect(0,0,320,320);
    ctx.imageSmoothingQuality='high';
    ctx.drawImage(source,(source.width-size)*this.x/100,(source.height-size)*this.y/100,size,size,0,0,320,320);
  }
  payload():string|null{
    if(this.removed)return '';
    if(!this.source)return null;
    return this.canvas.nativeElement.toDataURL('image/jpeg',0.86);
  }
  reset(remove=false){
    this.generation++;this.source?.close();this.source=undefined;
    this.removed=remove;this.editing.set(false);this.problem.set('');this.busy.set(false);
  }
  ngOnDestroy(){this.reset();}
}
