import { MessageAuthor } from '@prisma/client';
import { nomResponsable, type MessageSigne } from './responsable';

const MEI = {
  id: 's1',
  discordUserId: '900',
  minecraftUsername: 'MeiMC',
  discordUsername: 'mei.helper',
};

const du = (
  authorId: string | null,
  authorName: string | null,
  authorType: MessageAuthor = MessageAuthor.STAFF,
): MessageSigne => ({ authorType, authorId, authorName });

describe('nomResponsable', () => {
  it('reconnaît ses messages à son id Discord ou à son id Reborn', () => {
    expect(nomResponsable(MEI, [du('900', 'Mei')])).toBe('Mei');
    expect(nomResponsable(MEI, [du('s1', 'Mei')])).toBe('Mei');
  });

  it('prend le nom de son dernier message', () => {
    expect(
      nomResponsable(MEI, [
        du('900', 'Mei'),
        du('900', 'Mei Terumi'),
        du('901', 'Raiden'),
      ]),
    ).toBe('Mei Terumi');
  });

  it('jamais sur une ressemblance de nom, ni sur le message d’un joueur', () => {
    expect(
      nomResponsable(MEI, [
        du('901', 'Mei'),
        du(null, 'Mei'),
        du('s1', 'MeiMC', MessageAuthor.USER),
      ]),
    ).toBe('mei.helper');
  });

  it('sans Discord lié, un message sans auteur n’est pas le sien', () => {
    const sansDiscord = { ...MEI, discordUserId: null, discordUsername: null };
    expect(nomResponsable(sansDiscord, [du(null, 'Système')])).toBe('MeiMC');
  });

  it('un message sans nom ne remplace pas son pseudo', () => {
    expect(nomResponsable(MEI, [du('900', null)])).toBe('mei.helper');
  });
});
