import { translate as translateUi } from '../../i18n';
import { Component, Input, OnChanges, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { GAME_PLATFORMS, GamePlatform } from '../../shared/game-platforms';
@Component({selector:'app-platform-community',standalone:true,imports:[CommonModule],
 changeDetection:ChangeDetectionStrategy.OnPush,templateUrl:'./platform-community.html',styleUrl:'./platform-community.css'})
export class PlatformCommunity implements OnChanges {
  readonly tr = translateUi;

 @Input() counts:readonly {platform:GamePlatform;users:number}[]=[];
 rows:{id:string;label:string;icon:string;users:number;percent:number}[]=[];
 total=0;
 ngOnChanges(){
  const ordered=this.counts.filter(c=>c.users>0).sort((a,b)=>b.users-a.users || a.platform.localeCompare(b.platform));
  this.total=ordered.reduce((sum,c)=>sum+c.users,0);
  this.rows=ordered.map(c=>{
   const choice=GAME_PLATFORMS.find(p=>p.id===c.platform);
   return {id:c.platform,label:choice?.label || 'Outra plataforma',icon:choice?.icon || 'fa-solid fa-gamepad',users:c.users,percent:this.total?c.users/this.total*100:0};
  });
 }
 trackPlatform(index:number,item:{id:string}){return item.id;}
}
