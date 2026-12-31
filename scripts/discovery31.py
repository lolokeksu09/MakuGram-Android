"""Insert a day filter through Telegram's standard search chips, before setting the query."""
from features120 import JAVA, once

def apply(root):
    p = root / JAVA / 'ui/Adapters/FiltersView.java'
    mark = '    public static class DateData {'
    p.write_text(once(p.read_text(encoding='utf-8'), mark, '''    public static MediaFilterData ventrySearchDate(String title, long start, long end) {
        MediaFilterData item = new MediaFilterData(R.drawable.search_date_filled, title, null, FILTER_TYPE_DATE);
        item.setDate(new DateData(title, start, end));
        return item;
    }

''' + mark), encoding='utf-8')
    p = root / JAVA / 'ui/DialogsActivity.java'
    query = '            fragmentSearchField.editText.setText(searchString);'
    mark = '            showSearch(true, false, false);\n' + query
    # Small accounts otherwise get a contacts-only pager with no media tabs.
    p.write_text(once(p.read_text(encoding='utf-8'), mark, '''            boolean ventryDay = arguments != null && arguments.containsKey("ventrySearchStart");
            showSearch(true, false, false, initialSearchType >= 0 || ventryDay);
            if (ventryDay) {
                addSearchFilter(FiltersView.ventrySearchDate(arguments.getString("ventrySearchTitle"),
                        arguments.getLong("ventrySearchStart"), arguments.getLong("ventrySearchEnd")));
            }
''' + query), encoding='utf-8')
