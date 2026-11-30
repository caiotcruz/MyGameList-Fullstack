export const GAME_PLATFORMS = [
  {id:'STEAM',label:'Steam',icon:'fa-brands fa-steam'},
  {id:'NINTENDO',label:'Nintendo',icon:'fa-solid fa-gamepad'},
  {id:'XBOX',label:'Xbox',icon:'fa-brands fa-xbox'},
  {id:'PLAYSTATION',label:'PlayStation',icon:'fa-brands fa-playstation'},
  {id:'EPIC_GAMES',label:'Epic Games',icon:'fa-solid fa-desktop'},
  {id:'BATTLE_NET',label:'Battle.net',icon:'fa-brands fa-battle-net'},
  {id:'GOG',label:'GOG',icon:'fa-solid fa-desktop'},
  {id:'PC',label:'PC',icon:'fa-solid fa-computer'},
  {id:'MOBILE',label:'Mobile',icon:'fa-solid fa-mobile-screen'},
  {id:'OTHER',label:'Outra plataforma',icon:'fa-solid fa-gamepad'}
] as const;
export type GamePlatform = typeof GAME_PLATFORMS[number]['id'];

export const CATALOG_CONSOLES = [
  {id:'PC',label:'PC'}, {id:'PLAYSTATION',label:'PlayStation'},
  {id:'XBOX',label:'Xbox'}, {id:'NINTENDO',label:'Nintendo'}, {id:'MOBILE',label:'Mobile (Android / iOS)'}
] as const;
