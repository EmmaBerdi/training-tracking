import type { Block, BlockKind, Day } from '../types';

/** The block's kind: by id, else — a block that only has a key — the shared kind of that key. */
export function blockKindOf(block: Block, kinds: BlockKind[]): BlockKind | undefined {
  if (block.kindId) return kinds.find((k) => k.id === block.kindId);
  return block.kind && kinds.find((k) => k.key === block.kind);
}

/** The block of `kind`, with the key a shared kind still goes by and none for an own one. */
export function withKind(block: Block, kind: BlockKind): Block {
  const next: Block = { ...block, kindId: kind.id, kind: kind.key };
  if (!kind.key) delete next.kind;
  return next;
}

export interface KindUse {
  plan: string;
  block: string;
}

/**
 * The blocks of these plans that are of the kind, by plan title and block name. A plan may come
 * twice, as edited and as saved; a block named the same in both is listed once.
 */
export function kindUses(days: Day[], kind: BlockKind): KindUse[] {
  const uses = new Map<string, KindUse>();
  for (const day of days) {
    for (const b of day.blocks) {
      if (b.kindId !== kind.id && (b.kindId || !kind.key || b.kind !== kind.key)) continue;
      const use = { plan: day.title, block: b.name || kind.label };
      uses.set(JSON.stringify([day.id, use.block]), use);
    }
  }
  return [...uses.values()];
}
