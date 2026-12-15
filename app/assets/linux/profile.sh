# Sith Linux, for every login shell
export PATH="$HOME/.local/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin" BROWSER=xdg-open EDITOR=nano
[ -t 1 ] && [ ! -e /var/lib/sith/ready ] && sith-setup
PS1='\[\e[38;5;197m\]sith\[\e[0m\] \w \$ '
