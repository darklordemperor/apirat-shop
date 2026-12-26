import { Category } from '../core/api/api.models';

/** Two of them can have the same name below different ones, so a list to choose from says where each is. */
export function categoryPath(category: Category, categories: readonly Category[]): string {
  const parent = categories.find(({ id }) => id === category.parentId);
  return parent ? `${parent.name} › ${category.name}` : category.name;
}
