import { describe, expect, it } from 'vitest';
import type { Block, BlockKind, Day } from '../types';
import { blockKindOf, kindUses, withKind } from './blockKinds';

const kraft: BlockKind = {
  id: 'k1',
  key: 'kraft',
  label: 'Kraft',
  color: '#c6493e',
  custom: false,
};
const mobility: BlockKind = { id: 'm1', label: 'Mobility', color: '#a974c9', custom: true };
const kinds = [kraft, mobility];

const block = (b: Partial<Block>): Block => ({ name: '', ex: [], ...b });
const day = (id: string, title: string, blocks: Block[]): Day => ({
  id,
  short: id,
  sessionTypeId: 't',
  title,
  blocks,
});

describe('blockKindOf', () => {
  it('finds the kind by id', () => {
    expect(blockKindOf(block({ kindId: 'm1' }), kinds)).toBe(mobility);
  });

  it('finds the shared kind of a block that only has a key', () => {
    expect(blockKindOf(block({ kind: 'kraft' }), kinds)).toBe(kraft);
  });

  it('goes by the id where both are there', () => {
    expect(blockKindOf(block({ kindId: 'm1', kind: 'kraft' }), kinds)).toBe(mobility);
  });

  it('finds nothing before the kinds have loaded', () => {
    expect(blockKindOf(block({ kind: 'kraft' }), [])).toBeUndefined();
  });
});

describe('withKind', () => {
  it('keeps the key of a shared kind', () => {
    expect(withKind(block({ name: 'A', kindId: 'm1' }), kraft)).toEqual(
      block({ name: 'A', kindId: 'k1', kind: 'kraft' }),
    );
  });

  it('drops the key for an own kind', () => {
    const changed = withKind(block({ name: 'A', kindId: 'k1', kind: 'kraft' }), mobility);
    expect(changed).toEqual(block({ name: 'A', kindId: 'm1' }));
    expect('kind' in changed).toBe(false);
  });
});

describe('kindUses', () => {
  it('lists the blocks of the kind by plan and block', () => {
    const days = [
      day('a', 'Push A', [block({ name: 'Mobilität', kindId: 'm1' }), block({ kindId: 'k1' })]),
      day('b', 'Beine B', [block({ kindId: 'm1' })]),
    ];
    expect(kindUses(days, mobility)).toEqual([
      { plan: 'Push A', block: 'Mobilität' },
      { plan: 'Beine B', block: 'Mobility' },
    ]);
  });

  it('counts blocks that name a shared kind by key only', () => {
    expect(
      kindUses([day('a', 'Push A', [block({ name: 'Haupt', kind: 'kraft' })])], kraft),
    ).toEqual([{ plan: 'Push A', block: 'Haupt' }]);
  });

  it('lists a block once when a plan comes as edited and as saved', () => {
    const edited = day('a', 'Push A', [block({ name: 'Mobilität', kindId: 'm1' })]);
    expect(kindUses([edited, { ...edited }], mobility)).toHaveLength(1);
  });
});
