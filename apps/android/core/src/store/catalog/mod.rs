//! 符号 / 表情面板的内容：Core 编进程序的面板目录原样交给壳，壳按分类排格子，点了直接上屏。

mod section;

pub use section::CatalogSection;

use qingjian_core::catalog_sections;

/// 全部分类，按面板里的顺序。
pub fn catalog() -> Vec<CatalogSection> {
    catalog_sections()
        .iter()
        .map(|section| CatalogSection {
            group: section.group.label(),
            name: &section.name,
            items: section
                .items
                .iter()
                .map(|item| item.text.as_str())
                .collect(),
        })
        .collect()
}

pub(crate) fn catalog_json() -> String {
    serde_json::to_string(&catalog()).expect("面板目录总能序列化")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn catalog_has_symbols_then_emoji() {
        let sections = catalog();
        assert_eq!(sections.first().map(|s| s.group), Some("符号"));
        assert!(
            sections
                .iter()
                .any(|s| s.group == "表情" && s.items.contains(&"😂"))
        );
        assert!(sections.iter().all(|s| !s.items.is_empty()));
    }
}
